package io.github.arianshi.hdb.ingest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

/**
 * A small disk cache of downloaded payloads, one entry per key: {@code <key>.bin} holds the payload exactly as given
 * and {@code <key>.json} says where it came from and when.
 *
 * <p>It is a best-effort cache: an entry that cannot be read, no longer matches its metadata or has expired is a miss,
 * and a failed write is logged and otherwise ignored, so a cache problem never stops the application loading data.
 */
public final class DiskCache {

    /** A cache entry: the payload exactly as stored, where it came from, and when it was stored. */
    public record Cached(byte[] bytes, String url, Instant retrievedAt) {}

    /** What is stored beside the payload; {@code bytes} lets {@link #get} spot a payload that is not the one described. */
    record Meta(String url, Instant retrievedAt, long bytes) {}

    private static final Logger log = LoggerFactory.getLogger(DiskCache.class);
    private static final Pattern SAFE_KEY = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9._-]*");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Path dir;
    private final Duration ttl;
    private final Clock clock;

    /**
     * @param dir where the entries live; created on the first {@link #put}
     * @param ttl how long an entry stays fresh, counted from when it was stored
     */
    public DiskCache(Path dir, Duration ttl, Clock clock) {
        this.dir = dir;
        this.ttl = ttl;
        this.clock = clock;
    }

    /**
     * The entry for {@code key} if there is one that is still fresh and intact.
     *
     * @throws IllegalArgumentException when the key is not a plain file name
     */
    public Optional<Cached> get(String key) {
        Path payload = file(key, ".bin");
        Path meta = file(key, ".json");
        try {
            if (!Files.isRegularFile(meta) || !Files.isRegularFile(payload)) {
                return Optional.empty();
            }
            Meta stored = JSON.readValue(Files.readAllBytes(meta), Meta.class);
            Duration age = Duration.between(stored.retrievedAt(), clock.instant());
            // An entry stamped in the future (the clock went backwards) is not trusted to be fresh.
            if (age.isNegative() || age.compareTo(ttl) >= 0) {
                return Optional.empty();
            }
            if (Files.size(payload) != stored.bytes()) {
                log.warn("Ignoring cache entry {}: its payload does not match its metadata", key);
                return Optional.empty();
            }
            return Optional.of(new Cached(Files.readAllBytes(payload), stored.url(), stored.retrievedAt()));
        } catch (IOException | RuntimeException e) {
            log.warn("Ignoring unreadable cache entry {}: {}", key, e.toString());
            return Optional.empty();
        }
    }

    /**
     * Stores {@code bytes} under {@code key}, replacing any earlier entry, stamped with the current time.
     *
     * @param url where the payload came from
     * @throws IllegalArgumentException when the key is not a plain file name
     */
    public void put(String key, byte[] bytes, String url) {
        Path payload = file(key, ".bin");
        Path meta = file(key, ".json");
        try {
            Files.createDirectories(dir);
            // Payload first, metadata last, each swapped in by an atomic rename: a reader never meets half a file, and
            // get() ignores the brief moment in which the two disagree.
            replace(payload, bytes);
            replace(meta, JSON.writeValueAsBytes(new Meta(url, clock.instant(), bytes.length)));
        } catch (IOException | RuntimeException e) {
            log.warn("Could not cache {}: {}", key, e.toString());
        }
    }

    private void replace(Path target, byte[] content) throws IOException {
        Path temp = Files.createTempFile(dir, target.getFileName().toString(), ".tmp");
        try {
            Files.write(temp, content);
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private Path file(String key, String extension) {
        if (!SAFE_KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("unsafe cache key: '" + key + "'");
        }
        return dir.resolve(key + extension);
    }
}
