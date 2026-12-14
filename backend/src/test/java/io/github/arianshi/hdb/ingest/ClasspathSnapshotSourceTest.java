package io.github.arianshi.hdb.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;

class ClasspathSnapshotSourceTest {

    @TempDir
    Path dir;

    private ClasspathSnapshotSource source(Path gz, Path manifest) {
        return new ClasspathSnapshotSource(
                new DefaultResourceLoader(),
                Fixtures.props(gz.toUri().toString(), manifest.toUri().toString()));
    }

    @Test
    void readsBothFilesFromTheConfiguredLocations() throws IOException {
        byte[] gz = Fixtures.gzip(Fixtures.csv(Fixtures.ANG_MO_KIO_2017));
        Manifest manifest = Fixtures.manifest(gz, 1, Instant.parse("2026-12-13T08:00:00Z"));
        Path gzFile = Files.write(dir.resolve("snap.csv.gz"), gz);
        Path manifestFile = Files.write(dir.resolve("snap.json"), manifest.toJson());

        Snapshot snapshot = source(gzFile, manifestFile).load();

        assertThat(snapshot.bytes()).isEqualTo(gz);
        assertThat(snapshot.manifest()).isEqualTo(manifest);
    }

    @Test
    void aMissingSnapshotFileIsAClearError() throws IOException {
        Path manifestFile = Files.write(dir.resolve("snap.json"), "{}".getBytes());
        Path missing = dir.resolve("absent.csv.gz");

        assertThatThrownBy(() -> source(missing, manifestFile).load())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("absent.csv.gz");
    }

    @Test
    void anUnreadableManifestIsAClearError() throws IOException {
        Path gzFile = Files.write(dir.resolve("snap.csv.gz"), Fixtures.gzip(Fixtures.csv(Fixtures.ANG_MO_KIO_2017)));
        Path manifestFile = Files.writeString(dir.resolve("snap.json"), "this is not json");

        assertThatThrownBy(() -> source(gzFile, manifestFile).load())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("snap.json");
    }
}
