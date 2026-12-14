package io.github.arianshi.hdb.ingest;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import io.github.arianshi.hdb.AppProperties;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * The HTTP client settings, exercised against a real server on the loopback interface. These tests use the builder
 * directly: {@link DataGovClient} itself only ever talks https (see {@code DataGovClientTest}), so it cannot be
 * pointed at a plain-http test server.
 */
@Timeout(30)
class IngestConfigTest {

    private ExecutorService executor;
    private HttpServer server;
    private String origin;

    @BeforeEach
    void startServer() throws IOException {
        executor = Executors.newCachedThreadPool();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(executor);
        server.start();
        origin = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        executor.shutdownNow();
    }

    private void serve(String path, int status, byte[] body, String... headerNamesAndValues) {
        server.createContext(path, exchange -> {
            for (int i = 0; i < headerNamesAndValues.length; i += 2) {
                exchange.getResponseHeaders().add(headerNamesAndValues[i], headerNamesAndValues[i + 1]);
            }
            exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                try (OutputStream response = exchange.getResponseBody()) {
                    response.write(body);
                }
            }
            exchange.close();
        });
    }

    private static AppProperties props(Duration httpTimeout) {
        return Fixtures.props(URI.create(Fixtures.BASE_URL), httpTimeout);
    }

    @Test
    void followsRedirects() {
        serve("/old", 302, new byte[0], "Location", "/new");
        serve("/new", 200, "moved".getBytes(UTF_8));
        RestClient http = new IngestConfig().dataGovRestClientBuilder(props(Duration.ofSeconds(5))).build();

        String body = http.get().uri(origin + "/old").retrieve().body(String.class);

        assertThat(body).isEqualTo("moved");
    }

    @Test
    void appliesTheHttpTimeout() {
        server.createContext("/slow", exchange -> {
            try {
                Thread.sleep(3_000);
                exchange.sendResponseHeaders(200, -1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        RestClient http = new IngestConfig().dataGovRestClientBuilder(props(Duration.ofMillis(300))).build();

        assertThatThrownBy(() -> http.get().uri(origin + "/slow").retrieve().body(String.class))
                .isInstanceOf(ResourceAccessException.class);
    }

    @Test
    void neverFollowsARedirectFromHttpsToHttp() {
        HttpClient http = IngestConfig.httpClient(props(Duration.ofSeconds(7)));

        // NORMAL follows redirects except from https to http, so a download cannot be steered onto a plain connection.
        assertThat(http.followRedirects()).isEqualTo(HttpClient.Redirect.NORMAL);
        assertThat(http.connectTimeout()).hasValue(Duration.ofSeconds(7));
    }
}
