package io.github.arianshi.hdb.analytics;

import static io.github.arianshi.hdb.analytics.SummaryServiceTest.amk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.arianshi.hdb.data.GroupBy;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.support.AbstractAppTest;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/** The data was retrieved on 15 December 2024, so December is still in progress and is left out of comparisons. */
@TestPropertySource(properties = "test.retrieved-at=2024-12-15T02:00:00Z")
class PartialMonthTest extends AbstractAppTest {

    @Autowired
    SummaryService summaries;

    @Autowired
    TrendService trends;

    @Autowired
    RankingService rankings;

    @Test
    void partialLatestMonthIsExcludedFromYoy() {
        Summary s = summaries.summary(amk(null, null));

        assertThat(s.latestMonth()).isEqualTo(YearMonth.of(2024, 12));
        assertThat(s.latestMonthPartial()).isTrue();
        assertThat(s.yoyPct()).isCloseTo(2.3233, within(0.001));
    }

    @Test
    void partialPointFlagged() {
        List<Point> points = trends.trend(amk(null, null), Metric.MEDIAN_PRICE, GroupBy.NONE, 5).get(0).points();

        assertThat(points.get(points.size() - 1).partial()).isTrue();
        assertThat(points.subList(0, points.size() - 1)).noneMatch(Point::partial);
    }

    @Test
    void rankingWindowEndsAtTheLastCompleteMonth() {
        Ranking r = rankings.ranking(Filters.none(), Metric.MEDIAN_PRICE, 12, 1);

        assertThat(r.current().to()).isEqualTo(YearMonth.of(2024, 11));
    }
}
