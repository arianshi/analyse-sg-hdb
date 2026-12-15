package io.github.arianshi.hdb;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.analytics.SummaryService;
import io.github.arianshi.hdb.analytics.Summary;
import io.github.arianshi.hdb.analytics.TrendService;
import io.github.arianshi.hdb.analytics.Metric;
import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.data.DatasetState;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.data.GroupBy;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** The committed real snapshot, loaded the way the application loads it at startup. No test data is substituted. */
@SpringBootTest
class RealSnapshotTest {

    private static final ZoneId SINGAPORE = ZoneId.of("Asia/Singapore");

    @Autowired
    DataService data;

    @Autowired
    SummaryService summaries;

    @Autowired
    TrendService trends;

    @Test
    void loadsRealSnapshot() {
        DatasetState state = data.current();

        assertThat(state.meta().rows()).isGreaterThan(240_000);
        assertThat((double) state.dq().dropped() / state.dq().rowsIn()).isLessThan(0.01);
        assertThat(state.meta().towns().size()).isGreaterThanOrEqualTo(20);
        YearMonth retrieved = YearMonth.from(state.prov().retrievedAt().atZone(SINGAPORE));
        assertThat(state.meta().latestMonth()).isEqualTo(retrieved);
        assertThat(state.latestMonthPartial()).isTrue();
        assertThat(state.lastCompleteMonth()).isEqualTo(retrieved.minusMonths(1));
    }

    @Test
    void headlineNumbersAreSane() {
        Summary s = summaries.summary(Filters.none());

        assertThat(s.medianPrice()).isBetween(300_000.0, 1_000_000.0);
        assertThat(s.yoyPct()).isBetween(-30.0, 30.0);
    }

    @Test
    void filteredQueriesAreFast() {
        List<String> towns = data.current().meta().towns();
        long start = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            Filters f = new Filters(List.of(towns.get(i % towns.size())), List.of(), List.of(), List.of(),
                    YearMonth.of(2020, 1), null, null, null);
            summaries.summary(f);
            trends.trend(f, Metric.MEDIAN_PRICE, GroupBy.NONE, 8);
        }
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
    }
}
