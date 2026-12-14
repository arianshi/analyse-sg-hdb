package io.github.arianshi.hdb.analytics;

import static io.github.arianshi.hdb.analytics.SummaryServiceTest.amk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.data.GroupBy;
import io.github.arianshi.hdb.support.AbstractAppTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class TrendServiceTest extends AbstractAppTest {

    @Autowired
    TrendService trends;

    @Test
    void monthlyMedianForAmk() {
        List<Series> lines = trends.trend(amk(null, null), Metric.MEDIAN_PRICE, GroupBy.NONE, 5);

        assertThat(lines).hasSize(1);
        Series all = lines.get(0);
        assertThat(all.name()).isEqualTo("All");
        assertThat(all.points()).hasSize(36);
        assertThat(all.points().get(0).value()).isEqualTo(500_000.0);
        assertThat(all.points().get(35).value()).isEqualTo(535_000.0);
        assertThat(all.points().get(35).partial()).isFalse();
    }

    @Test
    void groupByTownKeepsTopN() {
        List<Series> lines = trends.trend(Filters.none(), Metric.MEDIAN_PRICE, GroupBy.TOWN, 1);

        assertThat(lines).extracting(Series::name).containsExactly("ANG MO KIO");
    }

    @Test
    void topOutOfRangeRejected() {
        assertThatThrownBy(() -> trends.trend(Filters.none(), Metric.MEDIAN_PRICE, GroupBy.TOWN, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> trends.trend(Filters.none(), Metric.MEDIAN_PRICE, GroupBy.TOWN, 31))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
