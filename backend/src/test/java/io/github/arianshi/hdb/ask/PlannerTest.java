package io.github.arianshi.hdb.ask;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.analytics.Window;
import io.github.arianshi.hdb.data.MetaInfo;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlannerTest {

    private static Intent intent(Integer from, Integer to, List<AnalysisKind> analyses) {
        return new Intent(true, null, List.of("BISHAN"), List.of(), from, to, Measure.PRICE, analyses);
    }

    @Test
    void windowFromYears() {
        Plan since2020 = Planner.plan(intent(2020, null, List.of(AnalysisKind.TREND)), RuleBasedIntentParserTest.VOCAB);
        assertThat(since2020.steps().get(0).window())
                .isEqualTo(new Window(YearMonth.of(2020, 1), YearMonth.of(2024, 12)));

        Plan untilTwentyTwentyThree = Planner.plan(intent(null, 2023, List.of(AnalysisKind.TREND)), RuleBasedIntentParserTest.VOCAB);
        assertThat(untilTwentyTwentyThree.steps().get(0).window())
                .isEqualTo(new Window(YearMonth.of(2017, 1), YearMonth.of(2023, 12)));
    }

    @Test
    void clipsToLastCompleteMonth() {
        Vocabulary vocab = Vocabulary.from(
                new MetaInfo(List.of("BISHAN"), List.of(), List.of(), List.of(), YearMonth.of(2017, 1), YearMonth.of(2024, 12), 0, 0, 0),
                YearMonth.of(2024, 11));

        Plan plan = Planner.plan(intent(null, 2024, List.of(AnalysisKind.TREND)), vocab);

        assertThat(plan.steps().get(0).window().to()).isEqualTo(YearMonth.of(2024, 11));
    }

    @Test
    void stepPerAnalysis() {
        Intent i = new Intent(
                true, null, List.of("BISHAN", "ANG MO KIO"), List.of("4 ROOM"), 2019, null, Measure.PRICE,
                List.of(AnalysisKind.COMPARE, AnalysisKind.TREND));

        Plan plan = Planner.plan(i, RuleBasedIntentParserTest.VOCAB);

        assertThat(plan.steps()).hasSize(2);
        assertThat(plan.steps()).allSatisfy(s -> {
            assertThat(s.filters().towns()).containsExactly("BISHAN", "ANG MO KIO");
            assertThat(s.filters().flatTypes()).containsExactly("4 ROOM");
        });
    }

    @Test
    void unanswerableGetsNoSteps() {
        Intent no = new Intent(false, "out of scope", List.of(), List.of(), null, null, Measure.PRICE, List.of());

        assertThat(Planner.plan(no, RuleBasedIntentParserTest.VOCAB).steps()).isEmpty();
    }
}
