package io.github.arianshi.hdb.insights;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.support.AbstractAppTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/** Retrieved mid-December 2024: every fact must say that the latest month is partial and was left out. */
@TestPropertySource(properties = "test.retrieved-at=2024-12-15T02:00:00Z")
class PartialInsightTest extends AbstractAppTest {

    @Autowired
    InsightService insights;

    @Test
    void insightsCarryPartialMonthCaveat() {
        var all = insights.insights(Filters.none());

        assertThat(all).isNotEmpty();
        assertThat(all).allSatisfy(f -> assertThat(f.caveats()).anyMatch(c -> c.contains("partial")));
    }
}
