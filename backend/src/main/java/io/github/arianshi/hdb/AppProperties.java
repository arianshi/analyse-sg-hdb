package io.github.arianshi.hdb;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * All application settings, bound from {@code app.*}. Defaults live in {@code application.yml}.
 */
@ConfigurationProperties("app")
public record AppProperties(
        boolean liveData,
        Path runtimeDir,
        String snapshotLocation,
        String manifestLocation,
        Path snapshotOutDir,
        Duration cacheTtl,
        URI datagovBaseUrl,
        String datasetId,
        String userAgent,
        Duration httpTimeout,
        int httpRetries,
        Duration httpBackoff,
        int minSample,
        String refreshApiKey,
        List<String> corsOrigins,
        Ask ask) {

    /** Settings for the Ask pipeline; the Anthropic key is optional and enables the LLM provider. */
    public record Ask(int maxRuns, Duration heartbeat, String anthropicApiKey, String anthropicModel) {}
}
