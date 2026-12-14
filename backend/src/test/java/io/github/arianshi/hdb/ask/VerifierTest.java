package io.github.arianshi.hdb.ask;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.analytics.Window;
import io.github.arianshi.hdb.insights.Fact;
import io.github.arianshi.hdb.insights.FactKind;
import io.github.arianshi.hdb.insights.FactValue;
import io.github.arianshi.hdb.insights.Scope;
import io.github.arianshi.hdb.insights.Unit;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class VerifierTest {

    private static final Window Y2024 = new Window(YearMonth.of(2024, 1), YearMonth.of(2024, 12));

    /** Median prices fell 6.8% in 2024; the current median is S$529,500. */
    private static final Fact F1 = new Fact(
            "F1",
            FactKind.GROWTH,
            "",
            Map.of(
                    "change", new FactValue(-6.8, Unit.PCT, "-6.8%"),
                    "current", new FactValue(529_500, Unit.SGD, "S$530,000")),
            Scope.ALL,
            Y2024,
            List.of("data.gov.sg:test"),
            List.of(),
            0.9);

    /** Bishan at S$729,500 and Ang Mo Kio at S$529,500 in 2024. */
    private static final Fact F2 = new Fact(
            "F2",
            FactKind.TOP_TOWNS,
            "",
            Map.of(
                    "town:BISHAN", new FactValue(729_500, Unit.SGD, "S$730,000"),
                    "town:ANG MO KIO", new FactValue(529_500, Unit.SGD, "S$530,000")),
            Scope.ALL,
            Y2024,
            List.of("data.gov.sg:test"),
            List.of(),
            0.8);

    private static final Verifier VERIFIER = new Verifier(Set.of("ANG MO KIO", "BISHAN", "PUNGGOL"));

    private static Verification check(String text, String... ids) {
        return VERIFIER.verify(new Draft(List.of(new Claim(text, List.of(ids))), "offline-template"), List.of(F1, F2));
    }

    private static boolean has(Verification v, IssueType type) {
        return v.issues().stream().anyMatch(i -> i.type() == type);
    }

    @Test
    void passesFaithfulClaim() {
        assertThat(check("Median prices fell 6.8% to S$530,000 in 2024", "F1").passed()).isTrue();
    }

    @Test
    void rejectsWrongDirection() {
        assertThat(has(check("Median prices grew 6.8% in 2024", "F1"), IssueType.DIRECTION_MISMATCH)).isTrue();
    }

    @Test
    void rejectsWrongSign() {
        assertThat(has(check("Prices changed +6.8% in 2024", "F1"), IssueType.DIRECTION_MISMATCH)).isTrue();
    }

    @Test
    void rejectsWrongNumber() {
        assertThat(has(check("Median prices fell 7.5% in 2024", "F1"), IssueType.NUMBER_MISMATCH)).isTrue();
    }

    @Test
    void rejectsUncitedAndUnknown() {
        assertThat(has(check("Median prices fell 6.8% in 2024"), IssueType.NO_CITATION)).isTrue();
        assertThat(has(check("Median prices fell 6.8% in 2024", "F9"), IssueType.UNKNOWN_FACT)).isTrue();
    }

    @Test
    void rejectsTownNotInFacts() {
        assertThat(has(check("Punggol prices fell 6.8%", "F1"), IssueType.TOWN_NOT_IN_FACTS)).isTrue();
    }

    @Test
    void rejectsYearOutsidePeriod() {
        assertThat(has(check("Median prices fell 6.8% in 2019", "F1"), IssueType.YEAR_OUT_OF_RANGE)).isTrue();
    }

    @Test
    void acceptsRoundedMoney() {
        assertThat(check("Bishan led at S$730,000", "F2").passed()).isTrue();
        assertThat(check("Bishan led at S$0.73M", "F2").passed()).isTrue();
        assertThat(has(check("Bishan led at S$740,000", "F2"), IssueType.NUMBER_MISMATCH)).isTrue();
    }

    @Test
    void ignoresStoreyAndFlatTypeDigits() {
        assertThat(check("4-room flats on storeys 07 TO 09 in Bishan cost S$730,000", "F2").passed()).isTrue();
    }

    @Test
    void feedbackListsIssues() {
        Verification v = check("Punggol prices grew 7.5% in 2019", "F1");

        assertThat(v.passed()).isFalse();
        String feedback = v.feedback(6);
        assertThat(feedback).contains("Sentence 1").contains("TOWN_NOT_IN_FACTS");
    }
}
