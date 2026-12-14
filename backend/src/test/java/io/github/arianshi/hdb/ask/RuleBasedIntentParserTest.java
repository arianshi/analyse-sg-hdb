package io.github.arianshi.hdb.ask;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.data.MetaInfo;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;

class RuleBasedIntentParserTest {

    static final Vocabulary VOCAB = Vocabulary.from(
            new MetaInfo(
                    List.of("ANG MO KIO", "BISHAN", "PUNGGOL", "TAMPINES", "KALLANG/WHAMPOA"),
                    List.of("3 ROOM", "4 ROOM", "5 ROOM", "EXECUTIVE"),
                    List.of("IMPROVED", "NEW GENERATION"),
                    List.of("01 TO 03", "04 TO 06"),
                    YearMonth.of(2017, 1),
                    YearMonth.of(2024, 12),
                    140_000,
                    1_818_000,
                    246_582),
            YearMonth.of(2024, 12));

    private final RuleBasedIntentParser parser = new RuleBasedIntentParser(() -> VOCAB);

    @Test
    void risersSince2020() {
        Intent i = parser.parse("Which towns rose most since 2020?");

        assertThat(i.answerable()).isTrue();
        assertThat(i.analyses()).containsExactly(AnalysisKind.RISERS);
        assertThat(i.yearFrom()).isEqualTo(2020);
        assertThat(i.yearTo()).isNull();
    }

    @Test
    void compareTwoTowns() {
        Intent i = parser.parse("Compare Bishan and AMK 4-room prices since 2019");

        assertThat(i.towns()).containsExactly("BISHAN", "ANG MO KIO");
        assertThat(i.flatTypes()).containsExactly("4 ROOM");
        assertThat(i.analyses()).contains(AnalysisKind.COMPARE);
        assertThat(i.yearFrom()).isEqualTo(2019);
    }

    @Test
    void leaseQuestion() {
        Intent i = parser.parse("How does remaining lease affect price per sqm?");

        assertThat(i.analyses()).containsExactly(AnalysisKind.LEASE);
        assertThat(i.measure()).isEqualTo(Measure.PRICE_PER_SQM);
    }

    @Test
    void defaultsToTrend() {
        Intent i = parser.parse("Punggol prices");

        assertThat(i.analyses()).containsExactly(AnalysisKind.TREND);
        assertThat(i.towns()).containsExactly("PUNGGOL");
    }

    @Test
    void unknownPlace() {
        Intent i = parser.parse("Prices in Sentosa");

        assertThat(i.answerable()).isFalse();
        assertThat(i.reason()).contains("Sentosa");
    }

    @Test
    void outOfScope() {
        assertThat(parser.parse("What is the rental yield in Tampines?").answerable()).isFalse();
        assertThat(parser.parse("What will prices be in 2030?").answerable()).isFalse();
    }

    @Test
    void yearsOutsideCoverage() {
        Intent i = parser.parse("Prices in 2015");

        assertThat(i.answerable()).isFalse();
        assertThat(i.reason()).contains("2017-01").contains("2024-12");
    }

    @Test
    void compareWithoutTwoTownsIsDropped() {
        Intent i = parser.parse("Compare Bishan prices");

        assertThat(i.analyses()).doesNotContain(AnalysisKind.COMPARE);
    }
}
