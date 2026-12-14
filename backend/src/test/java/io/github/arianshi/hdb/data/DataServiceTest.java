package io.github.arianshi.hdb.data;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.ingest.DqReport;
import io.github.arianshi.hdb.ingest.Provenance;
import io.github.arianshi.hdb.support.AbstractAppTest;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class DataServiceTest extends AbstractAppTest {

    @Autowired
    DataService service;

    @Test
    void loadsSnapshotAtStartup() {
        DatasetState state = service.current();

        assertThat(state.meta().rows()).isEqualTo(216);
        assertThat(state.prov().mode()).isEqualTo(Provenance.Mode.SNAPSHOT);
        assertThat(state.latestMonthPartial()).isFalse();
        assertThat(state.lastCompleteMonth()).isEqualTo(YearMonth.of(2024, 12));
    }

    @Test
    void partialMonthWhenRetrievedMidMonth() {
        Provenance prov = new Provenance(
                Provenance.Mode.LIVE,
                false,
                "d_test",
                "https://example.invalid/poll",
                Instant.parse("2024-12-15T02:00:00Z"),
                "0".repeat(64),
                Provenance.LICENCE,
                List.of());
        MetaInfo meta = new MetaInfo(
                List.of("ANG MO KIO"),
                List.of("4 ROOM"),
                List.of("MODEL A"),
                List.of("01 TO 03"),
                YearMonth.of(2024, 1),
                YearMonth.of(2024, 12),
                1,
                2,
                3);

        DatasetState state = DatasetState.of(prov, new DqReport(0, 0, Map.of(), List.of()), meta, Instant.now());

        assertThat(state.latestMonthPartial()).isTrue();
        assertThat(state.lastCompleteMonth()).isEqualTo(YearMonth.of(2024, 11));
    }

    @Test
    void reloadSwapsState() {
        DatasetState before = service.current();

        DatasetState after = service.reload();

        assertThat(after.loadedAt()).isAfter(before.loadedAt());
        assertThat(after.meta().rows()).isEqualTo(216);
        assertThat(service.current()).isSameAs(after);
    }
}
