package io.github.arianshi.hdb.ingest;

import io.github.arianshi.hdb.AppProperties;
import java.net.http.HttpClient;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Wiring for the ingest package. */
@Configuration(proxyBeanMethods = false)
class IngestConfig {

    /** The one clock of the application, so time can be controlled in one place. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    Sleeper sleeper() {
        return Sleeper.system();
    }

    /** The disk cache lives under the runtime directory, which is writable even where the rest of the disk is not. */
    @Bean
    DiskCache diskCache(AppProperties props, Clock clock) {
        return new DiskCache(props.runtimeDir().resolve("cache"), props.cacheTtl(), clock);
    }

    /**
     * The builder for calls to Data.gov.sg: the JDK HTTP client with {@code app.http-timeout} for connecting and for
     * waiting on a response. Prototype-scoped like the builder it replaces, so no caller can change another's.
     */
    @Bean
    @Scope("prototype")
    RestClient.Builder dataGovRestClientBuilder(AppProperties props) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(httpClient(props));
        requests.setReadTimeout(props.httpTimeout());
        return RestClient.builder().requestFactory(requests);
    }

    /**
     * Redirects are followed (the file URL may redirect), but the JDK's {@code NORMAL} policy never follows one from
     * https to http, so a download cannot be steered onto an unencrypted connection.
     */
    static HttpClient httpClient(AppProperties props) {
        return HttpClient.newBuilder()
                .connectTimeout(props.httpTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }
}
