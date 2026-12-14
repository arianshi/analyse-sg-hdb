package io.github.arianshi.hdb.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class StatsTest {

    @Test
    void pctChangeAndCagr() {
        assertThat(Stats.pctChange(100, 110)).isCloseTo(10.0, within(1e-9));
        assertThat(Stats.pctChange(0, 5)).isNull();
        assertThat(Stats.cagr(100, 121, 2)).isCloseTo(10.0, within(1e-9));
        assertThat(Stats.cagr(0, 121, 2)).isNull();
    }

    @Test
    void robustZFlagsSpikeEvenWhenMadIsZero() {
        double[] xs = IntStream.range(0, 35).mapToDouble(i -> i < 33 ? 0 : (i == 33 ? 100 : -100)).toArray();

        double[] z = Stats.robustZ(xs);

        assertThat(Math.abs(z[33])).isGreaterThan(3.5);
        assertThat(Math.abs(z[34])).isGreaterThan(3.5);
        for (int i = 0; i < 33; i++) {
            assertThat(z[i]).isZero();
        }
    }

    @Test
    void robustZOfEqualValuesIsZero() {
        assertThat(Stats.robustZ(new double[] {5, 5, 5})).containsOnly(0.0);
        assertThat(Stats.robustZ(new double[0])).isEmpty();
    }

    @Test
    void pearsonEdgeCases() {
        assertThat(Stats.pearson(new double[] {1, 2, 3}, new double[] {2, 4, 6})).isCloseTo(1.0, within(1e-9));
        assertThat(Stats.pearson(new double[] {1, 2, 3}, new double[] {7, 7, 7})).isNull();
        assertThat(Stats.pearson(new double[] {1}, new double[] {1})).isNull();
    }

    @Test
    void medianOfEvenAndOddCounts() {
        assertThat(Stats.median(new double[] {3, 1, 2})).isEqualTo(2.0);
        assertThat(Stats.median(new double[] {4, 1, 3, 2})).isEqualTo(2.5);
        assertThat(Stats.median(new double[0])).isNull();
    }
}
