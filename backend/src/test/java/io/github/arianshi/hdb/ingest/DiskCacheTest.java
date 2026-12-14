package io.github.arianshi.hdb.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.arianshi.hdb.ingest.DiskCache.Cached;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DiskCacheTest {

    private static final Instant T0 = Instant.parse("2026-12-13T08:00:00Z");
    private static final String KEY = Fixtures.DATASET_ID;
    private static final String URL = Fixtures.POLL_URL;
    private static final byte[] PAYLOAD = Fixtures.csv(Fixtures.ANG_MO_KIO_2017);

    @TempDir
    Path temp;

    private final Fixtures.MutableClock clock = new Fixtures.MutableClock(T0);

    private Path cacheDir() {
        return temp.resolve("cache");
    }

    private DiskCache cache() {
        return new DiskCache(cacheDir(), Duration.ofHours(24), clock);
    }

    @Test
    void roundTripsBytesUrlAndTime() {
        DiskCache cache = cache();
        cache.put(KEY, PAYLOAD, URL);

        Optional<Cached> hit = cache.get(KEY);

        assertThat(hit).isPresent();
        assertThat(hit.get().bytes()).isEqualTo(PAYLOAD);
        assertThat(hit.get().url()).isEqualTo(URL);
        assertThat(hit.get().retrievedAt()).isEqualTo(T0);
    }

    @Test
    void anUnknownKeyIsAMiss() {
        assertThat(cache().get(KEY)).isEmpty();
    }

    @Test
    void isFreshUntilTheTtlThenExpires() {
        DiskCache cache = cache();
        cache.put(KEY, PAYLOAD, URL);

        clock.advance(Duration.ofHours(24).minusSeconds(1));
        assertThat(cache.get(KEY)).isPresent();

        clock.advance(Duration.ofSeconds(1));
        assertThat(cache.get(KEY)).isEmpty();
    }

    @Test
    void aNewerPutReplacesTheOlderEntry() {
        DiskCache cache = cache();
        cache.put(KEY, PAYLOAD, URL);
        clock.advance(Duration.ofHours(2));
        byte[] newer = Fixtures.csv(Fixtures.BISHAN_2024_11);

        cache.put(KEY, newer, "https://example.test/newer");

        Cached hit = cache.get(KEY).orElseThrow();
        assertThat(hit.bytes()).isEqualTo(newer);
        assertThat(hit.url()).isEqualTo("https://example.test/newer");
        assertThat(hit.retrievedAt()).isEqualTo(T0.plus(Duration.ofHours(2)));
    }

    @Test
    void keysAreIndependent() {
        DiskCache cache = cache();
        cache.put("d_one", PAYLOAD, URL);

        assertThat(cache.get("d_two")).isEmpty();
        assertThat(cache.get("d_one")).isPresent();
    }

    @Test
    void anEntrySurvivesANewInstanceOverTheSameDirectory() {
        cache().put(KEY, PAYLOAD, URL);

        assertThat(cache().get(KEY)).isPresent();
    }

    @Test
    void damagedMetadataIsAMiss() throws IOException {
        cache().put(KEY, PAYLOAD, URL);
        Files.writeString(cacheDir().resolve(KEY + ".json"), "{ not json");

        assertThat(cache().get(KEY)).isEmpty();
    }

    @Test
    void aPayloadThatDoesNotMatchItsMetadataIsAMiss() throws IOException {
        cache().put(KEY, PAYLOAD, URL);
        Files.write(cacheDir().resolve(KEY + ".bin"), new byte[] {1, 2, 3});

        assertThat(cache().get(KEY)).isEmpty();
    }

    @Test
    void aPayloadWithoutMetadataIsAMiss() throws IOException {
        cache().put(KEY, PAYLOAD, URL);
        Files.delete(cacheDir().resolve(KEY + ".json"));

        assertThat(cache().get(KEY)).isEmpty();
    }

    @Test
    void anEntryFromTheFutureIsAMiss() {
        cache().put(KEY, PAYLOAD, URL);

        clock.set(T0.minus(Duration.ofHours(1)));

        assertThat(cache().get(KEY)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "../evil", "a/b", ".hidden", "with space"})
    void unsafeKeysAreRejected(String key) {
        DiskCache cache = cache();

        assertThatThrownBy(() -> cache.put(key, PAYLOAD, URL)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.get(key)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aFailedWriteDoesNotFailTheCaller() throws IOException {
        Files.writeString(cacheDir(), "a file where the directory should be");
        DiskCache cache = cache();

        cache.put(KEY, PAYLOAD, URL);

        assertThat(cache.get(KEY)).isEmpty();
    }

    @Test
    void leavesNoTemporaryFilesBehind() throws IOException {
        DiskCache cache = cache();
        cache.put(KEY, PAYLOAD, URL);
        cache.put(KEY, PAYLOAD, URL);

        try (Stream<Path> files = Files.list(cacheDir())) {
            assertThat(files.map(file -> file.getFileName().toString()))
                    .containsExactlyInAnyOrder(KEY + ".bin", KEY + ".json");
        }
    }
}
