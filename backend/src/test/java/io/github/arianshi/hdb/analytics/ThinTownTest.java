package io.github.arianshi.hdb.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.support.AbstractAppTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/** Sembawang has two sales in the data, below the minimum sample of three, so it must never be ranked. */
@TestPropertySource(properties = "test.data=grid+tiny")
class ThinTownTest extends AbstractAppTest {

    @Autowired
    RankingService rankings;

    @Test
    void rankingExcludesThinTowns() {
        Ranking r = rankings.ranking(Filters.none(), Metric.MEDIAN_PRICE, 12, 1);

        assertThat(r.towns()).extracting(TownRank::town).doesNotContain("SEMBAWANG");
        assertThat(r.towns()).extracting(TownRank::town).containsExactly("BISHAN", "ANG MO KIO");
    }
}
