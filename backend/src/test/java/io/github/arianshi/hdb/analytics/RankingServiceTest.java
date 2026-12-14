package io.github.arianshi.hdb.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.support.AbstractAppTest;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RankingServiceTest extends AbstractAppTest {

    @Autowired
    RankingService rankings;

    @Test
    void rankingByPrice2024() {
        Ranking r = rankings.ranking(Filters.none(), Metric.MEDIAN_PRICE, 12, 1);

        assertThat(r.current()).isEqualTo(new Window(YearMonth.of(2024, 1), YearMonth.of(2024, 12)));
        assertThat(r.previous()).isEqualTo(new Window(YearMonth.of(2023, 1), YearMonth.of(2023, 12)));
        assertThat(r.towns()).hasSize(2);

        TownRank bishan = r.towns().get(0);
        assertThat(bishan.town()).isEqualTo("BISHAN");
        assertThat(bishan.rank()).isEqualTo(1);
        assertThat(bishan.value()).isEqualTo(729_500.0);
        assertThat(bishan.previousRank()).isEqualTo(1);
        assertThat(bishan.changePct()).isCloseTo(1.6725, within(0.001));

        TownRank amk = r.towns().get(1);
        assertThat(amk.town()).isEqualTo("ANG MO KIO");
        assertThat(amk.rank()).isEqualTo(2);
        assertThat(amk.value()).isEqualTo(529_500.0);
        assertThat(amk.previousRank()).isEqualTo(2);
        assertThat(amk.changePct()).isCloseTo(2.3188, within(0.001));
    }

    @Test
    void previousRankNullBeforeData() {
        Ranking r = rankings.ranking(Filters.none(), Metric.MEDIAN_PRICE, 12, 5);

        assertThat(r.towns()).allSatisfy(t -> {
            assertThat(t.previousRank()).isNull();
            assertThat(t.changePct()).isNull();
        });
    }
}
