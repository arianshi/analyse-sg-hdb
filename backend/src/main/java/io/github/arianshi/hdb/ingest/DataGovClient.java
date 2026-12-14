package io.github.arianshi.hdb.ingest;

import io.github.arianshi.hdb.AppProperties;
import io.github.arianshi.hdb.ingest.DataSourceException.Code;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Downloads a dataset through Data.gov.sg's poll-download API: {@code GET {base}/datasets/{id}/poll-download} until
 * the reply says {@code DOWNLOAD_SUCCESS} (at most five polls), then {@code GET} the signed file URL it hands out.
 *
 * <p>Every failure is a {@link DataSourceException}:
 *
 * <ul>
 *   <li>HTTP 429: wait {@code Retry-After} seconds (else the backoff) and retry, up to {@code app.http-retries}
 *       times, then {@link Code#RATE_LIMITED};
 *   <li>HTTP 5xx or an I/O error: wait the backoff, which starts at {@code app.http-backoff} and doubles (1 s, 2 s,
 *       4 s by default), then {@link Code#UNAVAILABLE};
 *   <li>any other HTTP error, or a poll reply whose {@code code} is not 0: {@link Code#NOT_FOUND}, not retried;
 *   <li>still not ready after the last poll: {@link Code#TIMEOUT};
 *   <li>a reply that is not what the API promises, including a URL that is not https: {@link Code#SCHEMA}.
 * </ul>
 *
 * <p>Only https is ever used: a base URL or a download URL with any other scheme is refused before a request is made.
 * Messages never repeat a URL's query, because the signed file URL carries its signature there.
 */
@Component
public class DataGovClient {

    private static final Logger log = LoggerFactory.getLogger(DataGovClient.class);
    private static final int MAX_POLLS = 5;
    private static final String DOWNLOAD_SUCCESS = "DOWNLOAD_SUCCESS";

    /** The longest wait a {@code Retry-After} header can impose: startup should not hang on a server's say-so. */
    private static final Duration MAX_RETRY_AFTER = Duration.ofSeconds(30);

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RestClient http;
    private final AppProperties props;
    private final Sleeper sleeper;

    public DataGovClient(RestClient.Builder builder, AppProperties props, Sleeper sleeper) {
        this.http = builder.defaultHeader(HttpHeaders.USER_AGENT, props.userAgent()).build();
        this.props = props;
        this.sleeper = sleeper;
    }

    /**
     * Fetches the dataset's file.
     *
     * @return the file and the stable poll-download URL it was requested through
     * @throws DataSourceException when it cannot be fetched; see the class comment for the codes
     */
    public Download download(String datasetId) {
        URI pollUri = pollUri(datasetId);
        URI fileUri = awaitDownloadUrl(pollUri);
        byte[] bytes = get(fileUri);
        if (bytes.length == 0) {
            throw new DataSourceException(Code.SCHEMA, "the download from " + fileUri.getHost() + " is empty");
        }
        return new Download(bytes, pollUri.toString());
    }

    private URI pollUri(String datasetId) {
        URI base = props.datagovBaseUrl();
        requireHttps("the data.gov.sg base URL", base);
        return UriComponentsBuilder.fromUri(base)
                .pathSegment("datasets", datasetId, "poll-download")
                .build()
                .encode()
                .toUri();
    }

    private URI awaitDownloadUrl(URI pollUri) {
        for (int poll = 1; poll <= MAX_POLLS; poll++) {
            JsonNode reply = readReply(get(pollUri));
            JsonNode code = reply.path("code");
            if (!code.isIntegralNumber()) {
                throw new DataSourceException(Code.SCHEMA, "the poll reply has no numeric code");
            }
            if (code.asInt() != 0) {
                throw new DataSourceException(
                        Code.NOT_FOUND,
                        "data.gov.sg does not offer the dataset (code " + code.asInt() + "): "
                                + reply.path("errorMsg").stringValue(""));
            }
            JsonNode data = reply.path("data");
            if (DOWNLOAD_SUCCESS.equals(data.path("status").stringValue(""))) {
                return downloadUri(data.path("url").stringValue(""));
            }
            if (poll < MAX_POLLS) {
                sleeper.sleep(backoff(poll - 1));
            }
        }
        throw new DataSourceException(Code.TIMEOUT, "the download was still not ready after " + MAX_POLLS + " polls");
    }

    private static JsonNode readReply(byte[] body) {
        JsonNode reply;
        try {
            reply = JSON.readTree(body);
        } catch (JacksonException e) {
            throw new DataSourceException(Code.SCHEMA, "the poll reply is not JSON", e);
        }
        if (!reply.isObject()) {
            throw new DataSourceException(Code.SCHEMA, "the poll reply is not a JSON object");
        }
        return reply;
    }

    private static URI downloadUri(String url) {
        if (url.isBlank()) {
            throw new DataSourceException(Code.SCHEMA, "the poll reply says the download is ready but gives no URL");
        }
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            throw new DataSourceException(
                    Code.SCHEMA, "the poll reply gives a download URL that is not a URL: " + withoutQuery(url), e);
        }
        requireHttps("the download URL", uri);
        return uri;
    }

    private static void requireHttps(String what, URI uri) {
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new DataSourceException(
                    Code.SCHEMA, "refusing " + what + " because it is not https: " + withoutQuery(uri.toString()));
        }
        if (uri.getHost() == null) {
            throw new DataSourceException(Code.SCHEMA, what + " has no host: " + withoutQuery(uri.toString()));
        }
    }

    /** The URL without query or fragment, short enough for a log line: the signed file URL keeps its signature there. */
    private static String withoutQuery(String url) {
        String shown = url.split("[?#]", 2)[0];
        return shown.length() > 200 ? shown.substring(0, 200) + "..." : shown;
    }

    /** GET with the retry rules of the class comment; the body is never {@code null}. */
    private byte[] get(URI uri) {
        for (int attempt = 0; ; attempt++) {
            try {
                byte[] body = http.get().uri(uri).retrieve().body(byte[].class);
                return body == null ? new byte[0] : body;
            } catch (RestClientResponseException e) {
                int status = e.getStatusCode().value();
                if (status != 429 && status < 500) {
                    throw new DataSourceException(Code.NOT_FOUND, "HTTP " + status + " from " + uri.getHost(), e);
                }
                Duration wait = backoff(attempt);
                if (status == 429) {
                    wait = retryAfter(e.getResponseHeaders()).orElse(wait);
                }
                retryOrGiveUp(
                        attempt,
                        status == 429 ? Code.RATE_LIMITED : Code.UNAVAILABLE,
                        "HTTP " + status + " from " + uri.getHost(),
                        e,
                        wait);
            } catch (ResourceAccessException e) {
                retryOrGiveUp(
                        attempt,
                        Code.UNAVAILABLE,
                        "cannot reach " + uri.getHost() + " (" + e.getMostSpecificCause() + ")",
                        e,
                        backoff(attempt));
            }
        }
    }

    private void retryOrGiveUp(int attempt, Code code, String problem, Exception cause, Duration wait) {
        if (attempt >= props.httpRetries()) {
            throw new DataSourceException(code, problem + "; gave up after " + (attempt + 1) + " attempts", cause);
        }
        log.info("{}; retry {} of {} in {}", problem, attempt + 1, props.httpRetries(), wait);
        sleeper.sleep(wait);
    }

    /** {@code app.http-backoff} doubled for each retry already made. */
    private Duration backoff(int retriesMade) {
        return props.httpBackoff().multipliedBy(1L << retriesMade);
    }

    /** The {@code Retry-After} wait, capped; empty when absent or not a number of seconds (an HTTP date is ignored). */
    private static Optional<Duration> retryAfter(HttpHeaders headers) {
        String value = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (value == null) {
            return Optional.empty();
        }
        try {
            long seconds = Long.parseLong(value.strip());
            if (seconds < 0) {
                return Optional.empty();
            }
            Duration wait = Duration.ofSeconds(seconds);
            return Optional.of(wait.compareTo(MAX_RETRY_AFTER) > 0 ? MAX_RETRY_AFTER : wait);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
