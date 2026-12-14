package io.github.arianshi.hdb.ingest;

import static io.github.arianshi.hdb.ingest.Fixtures.ANG_MO_KIO_2017;
import static io.github.arianshi.hdb.ingest.Fixtures.BEDOK_2024_12;
import static io.github.arianshi.hdb.ingest.Fixtures.BISHAN_2024_11;
import static io.github.arianshi.hdb.ingest.Fixtures.DATASET_ID;
import static io.github.arianshi.hdb.ingest.Fixtures.POLL_URL;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.arianshi.hdb.AppProperties;
import io.github.arianshi.hdb.ingest.DataSourceException.Code;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SnapshotRefresherTest {

    private static final Instant NOW = Instant.parse("2026-12-13T08:30:12.345678Z");
    private static final byte[] CSV = Fixtures.csv(ANG_MO_KIO_2017, BISHAN_2024_11, BEDOK_2024_12);

    @TempDir
    Path out;

    private final DataGovClient client = mock(DataGovClient.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final AtomicInteger terminations = new AtomicInteger();

    private Path gzFile() {
        return out.resolve("hdb_resale_2017-onwards.csv.gz");
    }

    private Path manifestFile() {
        return out.resolve("manifest.json");
    }

    private SnapshotRefresher refresher() {
        return refresher(Fixtures.props(true, out), terminations::incrementAndGet);
    }

    private SnapshotRefresher refresher(AppProperties props, Runnable terminate) {
        return new SnapshotRefresher(client, props, clock, terminate);
    }

    @Test
    void writesGzAndManifest() throws IOException {
        when(client.download(DATASET_ID)).thenReturn(new Download(CSV, POLL_URL));

        Manifest returned = refresher().refresh();

        assertThat(gzFile()).isRegularFile();
        assertThat(manifestFile()).isRegularFile();
        byte[] gz = Files.readAllBytes(gzFile());
        Manifest onDisk = Manifest.fromJson(Files.readAllBytes(manifestFile()));
        assertThat(onDisk).isEqualTo(returned);
        assertThat(onDisk.rows()).isEqualTo(ResaleCsvParser.parse(gz).size()).isEqualTo(3);
        assertThat(onDisk.sha256()).isEqualTo(Fixtures.sha256(gz));
        assertThat(onDisk.bytes()).isEqualTo(gz.length);
        assertThat(Fixtures.gunzip(gz)).as("the download, byte for byte").isEqualTo(CSV);
        assertThat(onDisk.datasetId()).isEqualTo(DATASET_ID);
        assertThat(onDisk.title()).isEqualTo("Resale flat prices based on registration date from Jan-2017 onwards");
        assertThat(onDisk.licence()).isEqualTo("Singapore Open Data Licence v1.0");
        assertThat(onDisk.url()).isEqualTo(POLL_URL);
        assertThat(onDisk.retrievedAt()).isEqualTo(NOW.truncatedTo(ChronoUnit.SECONDS));
        assertThat(Files.readString(manifestFile())).endsWith("\n");
    }

    @Test
    void createsAMissingOutputDirectory() {
        when(client.download(DATASET_ID)).thenReturn(new Download(CSV, POLL_URL));
        Path nested = out.resolve("deeper/still");

        refresher(Fixtures.props(true, nested), () -> {}).refresh();

        assertThat(nested.resolve("hdb_resale_2017-onwards.csv.gz")).isRegularFile();
        assertThat(nested.resolve("manifest.json")).isRegularFile();
    }

    @Test
    void runWritesTheFilesThenTerminates() {
        when(client.download(DATASET_ID)).thenReturn(new Download(CSV, POLL_URL));
        AtomicBoolean filesExistWhenTerminated = new AtomicBoolean();
        SnapshotRefresher refresher = refresher(
                Fixtures.props(true, out),
                () -> filesExistWhenTerminated.set(Files.exists(gzFile()) && Files.exists(manifestFile())));

        refresher.run();

        assertThat(filesExistWhenTerminated).isTrue();
    }

    @Test
    void aFailedDownloadWritesNothingAndDoesNotTerminate() {
        when(client.download(DATASET_ID)).thenThrow(new DataSourceException(Code.RATE_LIMITED, "HTTP 429"));

        assertThatThrownBy(() -> refresher().run()).isInstanceOf(DataSourceException.class);

        assertThat(out).isEmptyDirectory();
        assertThat(terminations).hasValue(0);
    }

    @Test
    void anUnreadableDownloadNeverOverwritesTheSnapshot() throws IOException {
        Files.writeString(gzFile(), "committed snapshot");
        Files.writeString(manifestFile(), "committed manifest");
        when(client.download(DATASET_ID)).thenReturn(new Download("<html>busy</html>".getBytes(UTF_8), POLL_URL));

        assertThatThrownBy(() -> refresher().run())
                .isInstanceOfSatisfying(
                        DataSourceException.class, e -> assertThat(e.code()).isEqualTo(Code.SCHEMA));

        assertThat(Files.readString(gzFile())).isEqualTo("committed snapshot");
        assertThat(Files.readString(manifestFile())).isEqualTo("committed manifest");
        assertThat(terminations).hasValue(0);
    }

    @Test
    void aDownloadWithoutDataRowsIsRefused() throws IOException {
        Files.writeString(gzFile(), "committed snapshot");
        when(client.download(DATASET_ID)).thenReturn(new Download(Fixtures.csv(), POLL_URL));

        assertThatThrownBy(() -> refresher().refresh())
                .isInstanceOfSatisfying(
                        DataSourceException.class, e -> assertThat(e.code()).isEqualTo(Code.SCHEMA));

        assertThat(Files.readString(gzFile())).isEqualTo("committed snapshot");
        assertThat(manifestFile()).doesNotExist();
    }

    @Test
    void usesTheFileNamesOfTheConfiguredLocations() {
        when(client.download(DATASET_ID)).thenReturn(new Download(CSV, POLL_URL));
        AppProperties props = Fixtures.props(out, "file:/somewhere/else/mine.csv.gz", "classpath:custom/mine.json");

        refresher(props, () -> {}).refresh();

        assertThat(out.resolve("mine.csv.gz")).isRegularFile();
        assertThat(out.resolve("mine.json")).isRegularFile();
    }

    private final ApplicationContextRunner contexts = new ApplicationContextRunner()
            .withBean(DataGovClient.class, () -> client)
            .withBean(AppProperties.class, () -> Fixtures.props(true, out))
            .withBean(Clock.class, () -> clock)
            .withUserConfiguration(SnapshotRefresher.class);

    @Test
    void theRefresherIsNotActiveByDefault() {
        contexts.run(context -> assertThat(context).doesNotHaveBean(SnapshotRefresher.class));
    }

    @Test
    void theRefresherIsActiveInItsProfile() {
        contexts.withPropertyValues("spring.profiles.active=refresh-snapshot")
                .run(context -> assertThat(context).hasSingleBean(SnapshotRefresher.class));
    }
}
