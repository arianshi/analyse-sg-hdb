package io.github.arianshi.hdb.ingest;

import static io.github.arianshi.hdb.ingest.Fixtures.DATASET_ID;
import static io.github.arianshi.hdb.ingest.Fixtures.POLL_URL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServiceUnavailable;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import io.github.arianshi.hdb.ingest.DataSourceException.Code;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

class DataGovClientTest {

    private static final String FILE_URL = "https://s3.test/x.csv";
    private static final byte[] CSV = Fixtures.csv(Fixtures.ANG_MO_KIO_2017);
    private static final String PENDING = "{\"code\":0,\"data\":{\"status\":\"DOWNLOAD_PENDING\"},\"errorMsg\":\"\"}";

    private final List<Duration> sleeps = new ArrayList<>();
    private MockRestServiceServer server;
    private DataGovClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new DataGovClient(builder, Fixtures.props(true), sleeps::add);
    }

    private static String ready(String url) {
        return "{\"code\":0,\"data\":{\"status\":\"DOWNLOAD_SUCCESS\",\"url\":\"" + url + "\"},\"errorMsg\":\"\"}";
    }

    /** The real API answers the poll with 201 Created and a JSON body. */
    private static ResponseCreator reply(String json) {
        return withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(json);
    }

    private static ResponseCreator csv() {
        return withSuccess(CSV, MediaType.TEXT_PLAIN);
    }

    private void expectPoll(ResponseCreator response) {
        server.expect(requestTo(POLL_URL)).andExpect(method(HttpMethod.GET)).andRespond(response);
    }

    private void expectFile(String url, ResponseCreator response) {
        server.expect(requestTo(url)).andExpect(method(HttpMethod.GET)).andRespond(response);
    }

    private void assertFails(Code code, boolean retryable) {
        assertThatThrownBy(() -> client.download(DATASET_ID)).isInstanceOfSatisfying(DataSourceException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.retryable()).isEqualTo(retryable);
        });
    }

    @Test
    void downloadsViaPollFlow() {
        server.expect(requestTo(POLL_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.USER_AGENT, "analyse-sg-hdb/1.0"))
                .andRespond(reply(ready(FILE_URL)));
        server.expect(requestTo(FILE_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.USER_AGENT, "analyse-sg-hdb/1.0"))
                .andRespond(csv());

        Download download = client.download(DATASET_ID);

        assertThat(download.bytes()).isEqualTo(CSV);
        // The stable poll URL is what gets cited: the signed file URL expires within minutes.
        assertThat(download.url()).isEqualTo(POLL_URL);
        assertThat(sleeps).isEmpty();
        server.verify();
    }

    @Test
    void requestsTheSignedFileUrlExactly() {
        String signed = "https://s3.test/d_x/abc.csv"
                + "?X-Amz-Credential=AKIA%2F20261213%2Fap-southeast-1%2Fs3%2Faws4_request&X-Amz-Signature=ab12";
        expectPoll(reply(ready(signed)));
        expectFile(signed, csv());

        assertThat(client.download(DATASET_ID).bytes()).isEqualTo(CSV);
        server.verify();
    }

    @Test
    void pollsUntilReady() {
        expectPoll(reply(PENDING));
        expectPoll(reply(PENDING));
        expectPoll(reply(ready(FILE_URL)));
        expectFile(FILE_URL, csv());

        assertThat(client.download(DATASET_ID).bytes()).isEqualTo(CSV);

        assertThat(sleeps).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2));
        server.verify();
    }

    @Test
    void stopsPollingAfterFivePolls() {
        server.expect(times(5), requestTo(POLL_URL)).andRespond(reply(PENDING));

        assertFails(Code.TIMEOUT, true);

        assertThat(sleeps)
                .containsExactly(
                        Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(4), Duration.ofSeconds(8));
        server.verify();
    }

    @Test
    void retriesAfter429HonouringRetryAfter() {
        expectPoll(withStatus(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "2"));
        expectPoll(reply(ready(FILE_URL)));
        expectFile(FILE_URL, csv());

        assertThat(client.download(DATASET_ID).bytes()).isEqualTo(CSV);

        assertThat(sleeps).containsExactly(Duration.ofSeconds(2));
        server.verify();
    }

    @Test
    void givesUpAfterRetries() {
        server.expect(times(4), requestTo(POLL_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertFails(Code.RATE_LIMITED, true);

        // One attempt plus http-retries (3) more; with no Retry-After the wait is the backoff, doubling each time.
        assertThat(sleeps)
                .containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(4));
        server.verify();
    }

    @Test
    void capsAnAbsurdRetryAfter() {
        expectPoll(withStatus(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "3600"));
        expectPoll(reply(ready(FILE_URL)));
        expectFile(FILE_URL, csv());

        client.download(DATASET_ID);

        assertThat(sleeps).containsExactly(Duration.ofSeconds(30));
    }

    @Test
    void usesTheBackoffWhenRetryAfterIsAnHttpDate() {
        expectPoll(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, "Wed, 21 Oct 2026 07:28:00 GMT"));
        expectPoll(reply(ready(FILE_URL)));
        expectFile(FILE_URL, csv());

        client.download(DATASET_ID);

        assertThat(sleeps).containsExactly(Duration.ofSeconds(1));
    }

    @Test
    void retriesServerErrorsWithBackoffThenUnavailable() {
        server.expect(times(4), requestTo(POLL_URL)).andRespond(withServiceUnavailable());

        assertFails(Code.UNAVAILABLE, true);

        assertThat(sleeps)
                .containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(4));
        server.verify();
    }

    @Test
    void recoversFromAnIoError() {
        expectPoll(withException(new IOException("connection reset")));
        expectPoll(reply(ready(FILE_URL)));
        expectFile(FILE_URL, csv());

        assertThat(client.download(DATASET_ID).bytes()).isEqualTo(CSV);

        assertThat(sleeps).containsExactly(Duration.ofSeconds(1));
        server.verify();
    }

    @Test
    void keepsFailingIoErrorsEndInUnavailable() {
        server.expect(times(4), requestTo(POLL_URL)).andRespond(withException(new IOException("host unreachable")));

        assertFails(Code.UNAVAILABLE, true);

        assertThat(sleeps)
                .containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(4));
        server.verify();
    }

    @Test
    void retriesTheFileDownloadToo() {
        expectPoll(reply(ready(FILE_URL)));
        expectFile(FILE_URL, withServerError());
        expectFile(FILE_URL, csv());

        assertThat(client.download(DATASET_ID).bytes()).isEqualTo(CSV);

        assertThat(sleeps).containsExactly(Duration.ofSeconds(1));
        server.verify();
    }

    @Test
    void nonZeroCodeIsNotFound() {
        expectPoll(reply("{\"code\":1,\"data\":null,\"errorMsg\":\"Dataset not found\"}"));

        assertFails(Code.NOT_FOUND, false);

        assertThat(sleeps).isEmpty();
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404})
    void otherClientErrorsAreNotRetried(int status) {
        expectPoll(withStatus(HttpStatus.valueOf(status)));

        assertFails(Code.NOT_FOUND, false);

        assertThat(sleeps).isEmpty();
        server.verify();
    }

    @Test
    void aPollReplyThatIsNotJsonIsASchemaError() {
        expectPoll(withSuccess("<html>maintenance</html>", MediaType.TEXT_HTML));

        assertFails(Code.SCHEMA, false);
    }

    @Test
    void aPollReplyWithoutACodeIsASchemaError() {
        expectPoll(reply("{\"data\":{\"status\":\"DOWNLOAD_SUCCESS\",\"url\":\"" + FILE_URL + "\"}}"));

        assertFails(Code.SCHEMA, false);
    }

    @Test
    void readyWithoutAUrlIsASchemaError() {
        expectPoll(reply("{\"code\":0,\"data\":{\"status\":\"DOWNLOAD_SUCCESS\"},\"errorMsg\":\"\"}"));

        assertFails(Code.SCHEMA, false);
    }

    @Test
    void refusesNonHttpsDownloadUrl() {
        expectPoll(reply(ready("http://s3.test/x.csv")));

        assertThatThrownBy(() -> client.download(DATASET_ID))
                .isInstanceOfSatisfying(DataSourceException.class, e -> {
                    assertThat(e.code()).isEqualTo(Code.SCHEMA);
                    assertThat(e.retryable()).isFalse();
                    assertThat(e.getMessage()).contains("http://s3.test/x.csv");
                });

        // Only the poll was expected: a request to the http:// URL would have failed as an unexpected request.
        assertThat(sleeps).isEmpty();
        server.verify();
    }

    @Test
    void theRefusalDoesNotEchoTheSignedQuery() {
        expectPoll(reply(ready("http://s3.test/x.csv?X-Amz-Signature=topsecret")));

        assertThatThrownBy(() -> client.download(DATASET_ID))
                .isInstanceOfSatisfying(DataSourceException.class, e -> {
                    assertThat(e.code()).isEqualTo(Code.SCHEMA);
                    assertThat(e.getMessage()).contains("http://s3.test/x.csv").doesNotContain("topsecret");
                });
    }

    @Test
    void refusesANonHttpsBaseUrl() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer noRequestExpected = MockRestServiceServer.bindTo(builder).build();
        DataGovClient insecure = new DataGovClient(
                builder, Fixtures.props(URI.create("http://api.test/v1"), Duration.ofSeconds(20)), sleeps::add);

        assertThatThrownBy(() -> insecure.download(DATASET_ID))
                .isInstanceOfSatisfying(DataSourceException.class, e -> {
                    assertThat(e.code()).isEqualTo(Code.SCHEMA);
                    assertThat(e.getMessage()).contains("http://api.test/v1");
                });

        noRequestExpected.verify();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"file:///etc/passwd", "ftp://s3.test/x.csv", "not a url", "/relative/only", "https:///no-host"})
    void aDownloadUrlThatIsNotAnHttpsUrlIsASchemaError(String url) {
        expectPoll(reply(ready(url)));

        assertFails(Code.SCHEMA, false);
        server.verify();
    }

    @Test
    void anEmptyDownloadIsASchemaError() {
        expectPoll(reply(ready(FILE_URL)));
        expectFile(FILE_URL, withSuccess(new byte[0], MediaType.TEXT_PLAIN));

        assertFails(Code.SCHEMA, false);
    }
}
