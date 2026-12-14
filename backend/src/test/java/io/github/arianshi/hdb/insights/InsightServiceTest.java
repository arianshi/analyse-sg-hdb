package io.github.arianshi.hdb.insights;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.arianshi.hdb.analytics.Window;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.support.AbstractAppTest;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class InsightServiceTest extends AbstractAppTest {

    @Autowired
    InsightService insights;

    private Fact fact(List<Fact> all, String id) {
        return all.stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void yoyInsight() {
        Fact yoy = fact(insights.insights(Filters.none()), "yoy");

        assertThat(yoy.values().get("change").value()).isCloseTo(1.9433, within(0.001));
        assertThat(yoy.statement()).contains("rose 1.9%", "S$618,000", "S$630,000");
        assertThat(yoy.period()).isEqualTo(new Window(YearMonth.of(2023, 1), YearMonth.of(2024, 12)));
        assertThat(yoy.sources()).containsExactly("data.gov.sg:d_8b84c4ee58e3cfc0ece0d773c8ca6abc");
    }

    @Test
    void topAndCheapestTowns() {
        List<Fact> all = insights.insights(Filters.none());

        assertThat(fact(all, "top-towns").towns().iterator().next()).isEqualTo("BISHAN");
        assertThat(fact(all, "cheapest-towns").towns().iterator().next()).isEqualTo("ANG MO KIO");
    }

    @Test
    void growth5yOmittedWithoutHistory() {
        List<String> ids = insights.insights(Filters.none()).stream().map(Fact::id).toList();

        assertThat(ids).doesNotContain("growth-5y", "risers-5y");
        assertThat(ids).contains("yoy", "top-towns", "lease-effect", "storey-premium", "record-sale");
    }

    @Test
    void everyValueIsFinite() {
        for (Fact f : insights.insights(Filters.none())) {
            assertThat(f.values().values()).allSatisfy(v -> assertThat(Double.isFinite(v.value())).isTrue());
            assertThat(f.statement()).doesNotContain("NaN");
        }
    }

    @Test
    void thinGroupsNeverAppearInFacts() {
        // grid+tiny: Sembawang has two sales, below the minimum sample of three
        for (Fact f : insights.insights(Filters.none())) {
            assertThat(f.towns()).doesNotContain("SEMBAWANG");
        }
    }
}
