package io.github.arianshi.hdb.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.arianshi.hdb.support.TestData;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ResaleRepositoryTest {

    @TempDir
    Path temp;

    private DuckDbDataSource source;
    private ResaleRepository repo;

    @BeforeEach
    void open() {
        source = new DuckDbDataSource(temp.resolve("hdb.duckdb"), temp.resolve("tmp"));
        repo = new ResaleRepository(source);
    }

    @AfterEach
    void close() throws Exception {
        source.close();
    }

    private static Filters towns(String... names) {
        return new Filters(List.of(names), List.of(), List.of(), List.of(), null, null, null, null);
    }

    @Test
    void replaceAllRoundTrips() {
        repo.replaceAll(TestData.grid());

        assertThat(repo.count(Filters.none())).isEqualTo(216);
        MetaInfo meta = repo.meta();
        assertThat(meta.firstMonth()).isEqualTo(YearMonth.of(2022, 1));
        assertThat(meta.latestMonth()).isEqualTo(YearMonth.of(2024, 12));
        assertThat(meta.towns()).containsExactly("ANG MO KIO", "BISHAN");
        assertThat(meta.storeyRanges()).containsExactly("01 TO 03", "04 TO 06", "07 TO 09");
        assertThat(meta.rows()).isEqualTo(216);
    }

    @Test
    void replaceAllSwapsNotAppends() {
        repo.replaceAll(TestData.grid());
        repo.replaceAll(TestData.tiny());

        assertThat(repo.count(Filters.none())).isEqualTo(2);
    }

    @Test
    void filtersCombineWithAnd() {
        repo.replaceAll(TestData.grid());
        Filters bishanFourRoom =
                new Filters(List.of("BISHAN"), List.of("4 ROOM"), List.of(), List.of(), null, null, null, null);
        Filters bishanFrom2024 =
                new Filters(List.of("BISHAN"), List.of(), List.of(), List.of(), YearMonth.of(2024, 1), null, null, null);

        assertThat(repo.count(bishanFourRoom)).isZero();
        assertThat(repo.count(bishanFrom2024)).isEqualTo(36);
    }

    @Test
    void labelsMatchWhateverTheirCaseOrSpacing() {
        repo.replaceAll(TestData.grid());

        assertThat(repo.count(towns("  bishan ", "Ang  Mo Kio"))).isEqualTo(216);
    }

    @Test
    void priceRangeFilter() {
        repo.replaceAll(TestData.grid());
        Filters atLeast740k = new Filters(List.of(), List.of(), List.of(), List.of(), null, null, 740_000L, null);

        assertThat(repo.count(atLeast740k)).isEqualTo(6);
    }

    @Test
    void filtersValidate() {
        assertThatThrownBy(() -> Filters.none().withMonths(YearMonth.of(2024, 12), YearMonth.of(2024, 1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Filters(List.of(), List.of(), List.of(), List.of(), null, null, -1L, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Filters(List.of(), List.of(), List.of(), List.of(), null, null, 9L, 8L))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
