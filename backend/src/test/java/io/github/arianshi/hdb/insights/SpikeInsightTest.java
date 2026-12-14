package io.github.arianshi.hdb.insights;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.support.AbstractAppTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/** A S$200,000 spike in June 2024 must show up as an unusual month. */
@TestPropertySource(properties = "test.data=spike")
class SpikeInsightTest extends AbstractAppTest {

    @Autowired
    InsightService insights;

    @Test
    void anomalyFromSpike() {
        Fact anomalies = insights.insights(Filters.none()).stream()
                .filter(f -> f.id().equals("anomalies"))
                .findFirst()
                .orElseThrow();

        assertThat(anomalies.values()).containsKey("2024-06");
    }
}
