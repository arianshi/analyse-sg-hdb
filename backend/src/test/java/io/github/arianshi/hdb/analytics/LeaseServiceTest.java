package io.github.arianshi.hdb.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.data.LeaseBin;
import io.github.arianshi.hdb.data.StoreyStat;
import io.github.arianshi.hdb.support.AbstractAppTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class LeaseServiceTest extends AbstractAppTest {

    @Autowired
    LeaseService lease;

    @Test
    void leaseBinsAndCorrelation() {
        LeaseEffect effect = lease.leaseEffect(Filters.none(), 10);

        LeaseBin sixties = effect.bins().stream().filter(b -> b.loYears() == 60).findFirst().orElseThrow();
        assertThat(sixties.hiYears()).isEqualTo(70);
        assertThat(sixties.medianPsm()).isCloseTo(5_175.0, within(0.01));
        assertThat(sixties.n()).isEqualTo(108);

        LeaseBin seventies = effect.bins().stream().filter(b -> b.loYears() == 70).findFirst().orElseThrow();
        assertThat(seventies.medianPsm()).isCloseTo(5_979.17, within(0.01));
        assertThat(seventies.n()).isEqualTo(108);

        assertThat(effect.correlation()).isGreaterThan(0);
    }

    @Test
    void storeyPremiumOrder() {
        java.util.List<StoreyStat> storeys = lease.storeyPremium(Filters.none());

        assertThat(storeys).extracting(StoreyStat::storeyRange).containsExactly("01 TO 03", "04 TO 06", "07 TO 09");
        assertThat(storeys.get(0).medianPsm()).isCloseTo(5_500.0, within(0.01));
        assertThat(storeys.get(1).medianPsm()).isCloseTo(5_591.67, within(0.01));
        assertThat(storeys.get(2).medianPsm()).isCloseTo(5_683.33, within(0.01));
    }

    @Test
    void binWidthOutOfRangeRejected() {
        assertThatThrownBy(() -> lease.leaseEffect(Filters.none(), 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> lease.leaseEffect(Filters.none(), 51)).isInstanceOf(IllegalArgumentException.class);
    }
}
