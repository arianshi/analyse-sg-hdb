package io.github.arianshi.hdb.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.support.AbstractAppTest;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class SummaryServiceTest extends AbstractAppTest {

    @Autowired
    SummaryService summaries;

    static Filters amk(YearMonth from, YearMonth to) {
        return new Filters(List.of("ANG MO KIO"), List.of(), List.of(), List.of(), from, to, null, null);
    }

    @Test
    void summaryOfAmk2024() {
        Summary s = summaries.summary(amk(YearMonth.of(2024, 1), YearMonth.of(2024, 12)));

        assertThat(s.transactions()).isEqualTo(36);
        assertThat(s.medianPrice()).isEqualTo(529_500.0);
        assertThat(s.medianPsm()).isEqualTo(5_295.0);
        assertThat(s.latestMonth()).isEqualTo(YearMonth.of(2024, 12));
        assertThat(s.latestMonthPartial()).isFalse();
    }

    @Test
    void yoyForAmkAndAll() {
        assertThat(summaries.summary(amk(null, null)).yoyPct()).isCloseTo(2.3188, within(0.001));
        assertThat(summaries.summary(Filters.none()).yoyPct()).isCloseTo(1.9433, within(0.001));
    }

    @Test
    void zeroMatchFiltersReturnEmptyNotNaN() {
        Filters punggol = new Filters(List.of("PUNGGOL"), List.of(), List.of(), List.of(), null, null, null, null);

        Summary s = summaries.summary(punggol);

        assertThat(s.transactions()).isZero();
        assertThat(s.medianPrice()).isNull();
        assertThat(s.medianPsm()).isNull();
        assertThat(s.yoyPct()).isNull();
        assertThat(s.latestMonth()).isNull();
    }
}
