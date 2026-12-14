package io.github.arianshi.hdb.ingest;

import static io.github.arianshi.hdb.ingest.Fixtures.BEDOK_2024_12;
import static io.github.arianshi.hdb.ingest.Fixtures.BEDOK_2025_01;
import static io.github.arianshi.hdb.ingest.Fixtures.BEDOK_2025_02;
import static io.github.arianshi.hdb.ingest.Fixtures.BISHAN_2024_11;
import static io.github.arianshi.hdb.ingest.Fixtures.DATASET_ID;
import static io.github.arianshi.hdb.ingest.Fixtures.POLL_URL;
import static io.github.arianshi.hdb.ingest.Fixtures.ANG_MO_KIO_2017;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.arianshi.hdb.AppProperties;
import io.github.arianshi.hdb.ingest.DataSourceException.Code;
import io.github.arianshi.hdb.ingest.Fixtures.MutableClock;
import io.github.arianshi.hdb.ingest.Provenance.Mode;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.core.io.DefaultResourceLoader;

class DatasetLoaderTest {

    /** 12:00 in Singapore, in January 2025. */
    private static final Instant NOW = Instant.parse("2025-01-10T04:00:00Z");

    private static final Instant SNAPSHOT_TAKEN = Instant.parse("2024-12-20T04:00:00Z");
    private static final byte[] LIVE_CSV = Fixtures.csv(ANG_MO_KIO_2017, BISHAN_2024_11, BEDOK_2025_01);
    private static final Download LIVE = new Download(LIVE_CSV, POLL_URL);
    private static final Snapshot SNAPSHOT = snapshotOf(Fixtures.csv(BEDOK_2024_12, BISHAN_2024_11), SNAPSHOT_TAKEN);

    @TempDir
    Path temp;

    private final DataGovClient client = mock(DataGovClient.class);
    private final MutableClock clock = new MutableClock(NOW);

    private static Snapshot snapshotOf(byte[] csv, Instant takenAt) {
        byte[] gz = Fixtures.gzip(csv);
        return new Snapshot(gz, Fixtures.manifest(gz, ResaleCsvParser.parse(csv).size(), takenAt));
    }

    private DatasetLoader loader(boolean liveData) {
        return loader(liveData, () -> SNAPSHOT);
    }

    private DatasetLoader loader(boolean liveData, SnapshotSource snapshots) {
        AppProperties props = Fixtures.props(liveData);
        DiskCache cache = new DiskCache(temp.resolve("cache"), props.cacheTtl(), clock);
        return new DatasetLoader(client, cache, snapshots, props, clock);
    }

    private static List<String> towns(LoadedDataset data) {
        return data.sales().stream().map(Sale::town).toList();
    }

    @Test
    void offlineUsesSnapshotWithoutNetwork() {
        LoadedDataset data = loader(false).load();

        verifyNoInteractions(client);
        Provenance prov = data.prov();
        assertThat(prov.mode()).isEqualTo(Mode.SNAPSHOT);
        assertThat(prov.degraded()).isFalse();
        assertThat(prov.notes()).isEmpty();
        assertThat(prov.datasetId()).isEqualTo(DATASET_ID);
        assertThat(prov.url()).isEqualTo(SNAPSHOT.manifest().url());
        assertThat(prov.retrievedAt()).isEqualTo(SNAPSHOT_TAKEN);
        assertThat(prov.sha256()).isEqualTo(Fixtures.sha256(SNAPSHOT.bytes()));
        assertThat(prov.licence()).isEqualTo("Singapore Open Data Licence v1.0");
        assertThat(towns(data)).containsExactly("BEDOK", "BISHAN");
        assertThat(data.dq().rowsIn()).isEqualTo(2);
        assertThat(data.dq().rowsOut()).isEqualTo(2);
        assertThat(temp.resolve("cache")).as("offline mode touches no cache").doesNotExist();
    }

    @Test
    void liveSuccessIsCachedThenServedFromCache() {
        when(client.download(DATASET_ID)).thenReturn(LIVE);
        DatasetLoader loader = loader(true);

        LoadedDataset first = loader.load();

        Provenance live = first.prov();
        assertThat(live.mode()).isEqualTo(Mode.LIVE);
        assertThat(live.degraded()).isFalse();
        assertThat(live.notes()).isEmpty();
        assertThat(live.datasetId()).isEqualTo(DATASET_ID);
        assertThat(live.url()).isEqualTo(POLL_URL);
        assertThat(live.retrievedAt()).isEqualTo(NOW);
        assertThat(live.sha256()).isEqualTo(Fixtures.sha256(LIVE_CSV));
        assertThat(live.licence()).isEqualTo("Singapore Open Data Licence v1.0");
        assertThat(towns(first)).containsExactly("ANG MO KIO", "BISHAN", "BEDOK");
        assertThat(first.dq().rowsIn()).isEqualTo(3);

        clock.advance(Duration.ofHours(1));
        LoadedDataset second = loader.load();

        Provenance cached = second.prov();
        assertThat(cached.mode()).isEqualTo(Mode.CACHE);
        assertThat(cached.degraded()).isFalse();
        assertThat(cached.url()).isEqualTo(POLL_URL);
        assertThat(cached.retrievedAt()).as("when it was fetched, not when it was read").isEqualTo(NOW);
        assertThat(cached.sha256()).isEqualTo(live.sha256());
        assertThat(second.sales()).isEqualTo(first.sales());
        verify(client, times(1)).download(DATASET_ID);
    }

    @Test
    void aStaleCacheEntryIsFetchedAgain() {
        when(client.download(DATASET_ID)).thenReturn(LIVE);
        DatasetLoader loader = loader(true);
        loader.load();

        clock.advance(Duration.ofHours(24));
        LoadedDataset again = loader.load();

        assertThat(again.prov().mode()).isEqualTo(Mode.LIVE);
        assertThat(again.prov().retrievedAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
        verify(client, times(2)).download(DATASET_ID);
    }

    @Test
    void liveFailureFallsBackDegraded() {
        when(client.download(DATASET_ID)).thenThrow(new DataSourceException(Code.RATE_LIMITED, "HTTP 429"));

        LoadedDataset data = loader(true).load();

        assertThat(data.prov().mode()).isEqualTo(Mode.SNAPSHOT);
        assertThat(data.prov().degraded()).isTrue();
        assertThat(data.prov().notes()).containsExactly("live fetch failed: RATE_LIMITED");
        assertThat(data.prov().retrievedAt()).isEqualTo(SNAPSHOT_TAKEN);
        assertThat(towns(data)).containsExactly("BEDOK", "BISHAN");
    }

    @ParameterizedTest
    @EnumSource(Code.class)
    void everyFailureCodeIsNamedInTheNote(Code code) {
        when(client.download(DATASET_ID)).thenThrow(new DataSourceException(code, "failure " + code));

        LoadedDataset data = loader(true).load();

        assertThat(data.prov().mode()).isEqualTo(Mode.SNAPSHOT);
        assertThat(data.prov().degraded()).isTrue();
        assertThat(data.prov().notes()).containsExactly("live fetch failed: " + code);
    }

    @Test
    void badLivePayloadFallsBack() {
        when(client.download(DATASET_ID)).thenReturn(new Download("garbage".getBytes(UTF_8), POLL_URL));
        DatasetLoader loader = loader(true);

        LoadedDataset data = loader.load();

        assertThat(data.prov().mode()).isEqualTo(Mode.SNAPSHOT);
        assertThat(data.prov().degraded()).isTrue();
        assertThat(data.prov().notes()).anyMatch(note -> note.contains("SCHEMA"));
        loader.load();
        verify(client, times(2)).download(DATASET_ID);
    }

    @Test
    void aHeaderOnlyLivePayloadFallsBack() {
        when(client.download(DATASET_ID)).thenReturn(new Download(Fixtures.csv(), POLL_URL));

        LoadedDataset data = loader(true).load();

        assertThat(data.prov().mode()).isEqualTo(Mode.SNAPSHOT);
        assertThat(data.prov().degraded()).isTrue();
        assertThat(data.prov().notes()).containsExactly("live fetch failed: SCHEMA");
    }

    @Test
    void aLivePayloadWithNoValidRowFallsBack() {
        String zeroPrice =
                "2017-01,ANG MO KIO,2 ROOM,406,ANG MO KIO AVE 10,10 TO 12,44,Improved,1979,61 years 04 months,0";
        when(client.download(DATASET_ID)).thenReturn(new Download(Fixtures.csv(zeroPrice), POLL_URL));

        LoadedDataset data = loader(true).load();

        assertThat(data.prov().mode()).isEqualTo(Mode.SNAPSHOT);
        assertThat(data.prov().degraded()).isTrue();
        assertThat(data.prov().notes()).containsExactly("live fetch failed: SCHEMA");
    }

    @Test
    void loadFreshBypassesAFreshCacheEntry() {
        when(client.download(DATASET_ID)).thenReturn(LIVE);
        DatasetLoader loader = loader(true);
        loader.load();

        LoadedDataset fresh = loader.loadFresh();

        assertThat(fresh.prov().mode()).isEqualTo(Mode.LIVE);
        assertThat(fresh.prov().retrievedAt()).isEqualTo(NOW);
        verify(client, times(2)).download(DATASET_ID);
    }

    @ParameterizedTest
    @CsvSource({"2025-01-31T17:00:00Z, 2", "2025-01-31T15:59:00Z, 1"})
    void cleansWithTheRetrievalMonthInSingapore(Instant now, int kept) {
        // 17:00Z on 31 Jan is already 1 Feb in Singapore, so February sales are not in the future; 15:59Z is not.
        clock.set(now);
        when(client.download(DATASET_ID))
                .thenReturn(new Download(Fixtures.csv(BEDOK_2025_01, BEDOK_2025_02), POLL_URL));

        LoadedDataset data = loader(true).load();

        assertThat(data.prov().mode()).isEqualTo(Mode.LIVE);
        assertThat(data.sales()).hasSize(kept);
        assertThat(data.dq().count(DqCode.INVALID_MONTH)).isEqualTo(2 - kept);
    }

    @Test
    void aSnapshotIsCleanedAtItsOwnRetrievalMonth() {
        Snapshot snapshot = snapshotOf(Fixtures.csv(BEDOK_2024_12, BEDOK_2025_01), SNAPSHOT_TAKEN);

        LoadedDataset data = loader(false, () -> snapshot).load();

        assertThat(towns(data)).hasSize(1);
        assertThat(data.dq().count(DqCode.INVALID_MONTH))
                .as("a sale dated after the snapshot was taken is not valid, whatever today is")
                .isEqualTo(1);
    }

    @Test
    void aBrokenSnapshotIsNotSwallowed() {
        SnapshotSource broken = () -> {
            throw new IllegalStateException("no snapshot here");
        };
        when(client.download(DATASET_ID)).thenThrow(new DataSourceException(Code.UNAVAILABLE, "down"));

        assertThatThrownBy(() -> loader(false, broken).load()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> loader(true, broken).load()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aSnapshotWithNoValidRowIsRejected() {
        Snapshot empty = snapshotOf(Fixtures.csv(), SNAPSHOT_TAKEN);

        assertThatThrownBy(() -> loader(false, () -> empty).load())
                .isInstanceOfSatisfying(
                        DataSourceException.class, e -> assertThat(e.code()).isEqualTo(Code.SCHEMA));
    }

    /** The real files packaged with the application, found through the default {@code classpath:} locations. */
    private static ClasspathSnapshotSource committedSnapshot() {
        return new ClasspathSnapshotSource(new DefaultResourceLoader(), Fixtures.props(false));
    }

    @Test
    void committedSnapshotMatchesManifest() {
        Snapshot snapshot = committedSnapshot().load();
        Manifest manifest = snapshot.manifest();

        // Plain numbers on purpose: a failing assertion on a 3 MB array or a 247k-row list would print all of it.
        assertThat((long) snapshot.bytes().length).isEqualTo(manifest.bytes());
        assertThat(Fixtures.sha256(snapshot.bytes())).isEqualTo(manifest.sha256());
        assertThat(ResaleCsvParser.parse(snapshot.bytes()).size()).isEqualTo(manifest.rows());
        assertThat(manifest.datasetId()).isEqualTo(DATASET_ID);
        assertThat(manifest.licence()).isEqualTo("Singapore Open Data Licence v1.0");
        assertThat(manifest.url()).as("the stable poll-download URL, never a signed file URL").isEqualTo(POLL_URL);
    }

    @Test
    void committedSnapshotLoadsOfflineWithEveryRowAccountedFor() {
        ClasspathSnapshotSource source = committedSnapshot();
        AppProperties props = Fixtures.props(false);
        DiskCache cache = new DiskCache(temp.resolve("cache"), props.cacheTtl(), clock);

        LoadedDataset data = new DatasetLoader(client, cache, source, props, clock).load();

        Manifest manifest = source.load().manifest();
        assertThat(data.prov().mode()).isEqualTo(Mode.SNAPSHOT);
        assertThat(data.prov().degraded()).isFalse();
        assertThat(data.prov().sha256()).isEqualTo(manifest.sha256());
        assertThat(data.prov().retrievedAt()).isEqualTo(manifest.retrievedAt());
        assertThat(data.dq().rowsIn()).isEqualTo(manifest.rows());
        assertThat(data.dq().rowsOut() + data.dq().dropped()).isEqualTo(data.dq().rowsIn());
        assertThat(data.sales().size()).isEqualTo(data.dq().rowsOut()).isPositive();
        verifyNoInteractions(client);
    }
}
