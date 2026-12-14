package io.github.arianshi.hdb.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.support.AbstractAppTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class DistributionServiceTest extends AbstractAppTest {

    @Autowired
    DistributionService distribution;

    @Test
    void histogramCountsEveryRow() {
        Histogram h = distribution.histogram(Filters.none(), 30);

        assertThat(h.total()).isEqualTo(216);
        assertThat(h.bins()).hasSize(30);
        assertThat(h.bins().stream().mapToLong(b -> b.count()).sum()).isEqualTo(216);
        assertThat(h.bins().get(0).lo()).isEqualTo(490_000);
        assertThat(h.bins().get(29).hi()).isEqualTo(745_000);
    }

    @Test
    void emptyHistogram() {
        Filters punggol = new Filters(List.of("PUNGGOL"), List.of(), List.of(), List.of(), null, null, null, null);

        Histogram h = distribution.histogram(punggol, 10);

        assertThat(h.bins()).isEmpty();
        assertThat(h.total()).isZero();
    }

    @Test
    void binCountOutOfRangeRejected() {
        assertThatThrownBy(() -> distribution.histogram(Filters.none(), 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> distribution.histogram(Filters.none(), 101)).isInstanceOf(IllegalArgumentException.class);
    }
}
