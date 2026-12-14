package io.github.arianshi.hdb.ingest;

import io.github.arianshi.hdb.AppProperties;
import io.github.arianshi.hdb.ingest.DataSourceException.Code;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.zip.GZIPOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Replaces the committed snapshot with a fresh download. Run it from {@code backend/} with
 * {@code ./mvnw spring-boot:run -Dspring-boot.run.profiles=refresh-snapshot}: it downloads the dataset, gzips it,
 * counts its rows, writes the gzip file and {@code manifest.json} to {@code app.snapshot-out-dir}, and then ends the
 * JVM so the command returns. Nothing is written unless the download parses as the dataset's CSV with at least one
 * data row, so a bad download can never overwrite a good snapshot.
 */
@Component
@Profile("refresh-snapshot")
public class SnapshotRefresher implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(SnapshotRefresher.class);
    private static final String TITLE = "Resale flat prices based on registration date from Jan-2017 onwards";

    private final DataGovClient client;
    private final AppProperties props;
    private final Clock clock;
    private final Runnable terminate;

    @Autowired
    SnapshotRefresher(DataGovClient client, AppProperties props, Clock clock, ConfigurableApplicationContext context) {
        this(client, props, clock, () -> System.exit(SpringApplication.exit(context, () -> 0)));
    }

    /** {@code terminate} is what ends the JVM after a successful refresh; tests pass something harmless. */
    SnapshotRefresher(DataGovClient client, AppProperties props, Clock clock, Runnable terminate) {
        this.client = client;
        this.props = props;
        this.clock = clock;
        this.terminate = terminate;
    }

    @Override
    public void run(String... args) {
        Manifest manifest = refresh();
        log.info(
                "Wrote {} rows ({} bytes gzipped, sha256 {}) to {}",
                manifest.rows(),
                manifest.bytes(),
                manifest.sha256(),
                props.snapshotOutDir().toAbsolutePath());
        terminate.run();
    }

    /** Downloads and writes both files. A failure leaves the existing files untouched. */
    Manifest refresh() {
        String datasetId = props.datasetId();
        Download download = client.download(datasetId);
        int rows = ResaleCsvParser.parse(download.bytes()).size();
        if (rows == 0) {
            throw new DataSourceException(Code.SCHEMA, "the download has no data rows; the snapshot was not changed");
        }
        byte[] gz = gzip(download.bytes());
        Manifest manifest = new Manifest(
                datasetId,
                TITLE,
                download.url(),
                clock.instant().truncatedTo(ChronoUnit.SECONDS),
                Manifest.sha256Hex(gz),
                gz.length,
                rows,
                Provenance.LICENCE);
        Path dir = props.snapshotOutDir();
        try {
            Files.createDirectories(dir);
            Files.write(dir.resolve(fileName(props.snapshotLocation())), gz);
            Files.write(dir.resolve(fileName(props.manifestLocation())), manifest.toJson());
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write the snapshot to " + dir.toAbsolutePath(), e);
        }
        return manifest;
    }

    /** The file name the reading side uses: the last part of {@code classpath:snapshots/x.gz} is {@code x.gz}. */
    private static String fileName(String location) {
        String afterSlash = location.substring(location.lastIndexOf('/') + 1);
        return afterSlash.substring(afterSlash.lastIndexOf(':') + 1);
    }

    private static byte[] gzip(byte[] bytes) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length / 4);
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }
}
