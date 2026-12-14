package io.github.arianshi.hdb.support;

import io.github.arianshi.hdb.ingest.SnapshotSource;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Replaces the committed snapshot with a test dataset. {@code test.data} picks it ({@code grid} by default) and
 * {@code test.retrieved-at} sets when it was "downloaded".
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestDataConfig {

    @Bean
    @Primary
    SnapshotSource testSnapshot(
            @Value("${test.data:grid}") String which,
            @Value("${test.retrieved-at:2025-01-10T00:00:00Z}") String retrievedAt) {
        return () -> TestData.snapshot(which, Instant.parse(retrievedAt));
    }
}
