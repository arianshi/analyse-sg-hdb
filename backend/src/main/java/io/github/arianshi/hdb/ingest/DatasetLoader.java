package io.github.arianshi.hdb.ingest;

import io.github.arianshi.hdb.AppProperties;
import io.github.arianshi.hdb.ingest.DataSourceException.Code;
import io.github.arianshi.hdb.ingest.Provenance.Mode;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Gets the dataset from the best available place and cleans it.
 *
 * <ol>
 *   <li>{@code app.live-data=false}: the committed snapshot, not degraded, and the network is never touched.
 *   <li>Otherwise a fresh disk-cache entry ({@link Mode#CACHE}), else a download from Data.gov.sg ({@link Mode#LIVE}),
 *       which is cached once it has proved to be usable data.
 *   <li>Any {@link DataSourceException} on that path, including a payload that is not usable data, falls back to the
 *       snapshot, marked degraded with the note {@code "live fetch failed: <CODE>"}.
 * </ol>
 *
 * <p>Whatever the source, a payload with no data rows, or none that is a valid sale, is a {@link Code#SCHEMA}
 * failure: an upstream change must not replace the data with nothing.
 *
 * <p>Rows are cleaned against the month of retrieval in Singapore: a sale dated after it is invalid. The latest month
 * is therefore the one in progress, and later tasks flag it as partial.
 */
@Service
public class DatasetLoader {

    private static final Logger log = LoggerFactory.getLogger(DatasetLoader.class);
    private static final ZoneId SINGAPORE = ZoneId.of("Asia/Singapore");

    private final DataGovClient client;
    private final DiskCache cache;
    private final SnapshotSource snapshots;
    private final AppProperties props;
    private final Clock clock;

    public DatasetLoader(
            DataGovClient client, DiskCache cache, SnapshotSource snapshots, AppProperties props, Clock clock) {
        this.client = client;
        this.cache = cache;
        this.snapshots = snapshots;
        this.props = props;
        this.clock = clock;
    }

    /**
     * @throws IllegalStateException when the snapshot itself cannot be read
     * @throws DataSourceException when the snapshot, being the last resort, is not usable data
     */
    public LoadedDataset load() {
        return obtain(false);
    }

    /**
     * Like {@link #load()}, but a fresh cache entry is not used: the data is downloaded again. A refresh asks for this,
     * so it never returns data that was fetched up to a day earlier.
     *
     * @throws IllegalStateException when the snapshot itself cannot be read
     * @throws DataSourceException when the snapshot, being the last resort, is not usable data
     */
    public LoadedDataset loadFresh() {
        return obtain(true);
    }

    private LoadedDataset obtain(boolean bypassCache) {
        if (!props.liveData()) {
            return fromSnapshot(false, List.of());
        }
        String datasetId = props.datasetId();
        try {
            Optional<DiskCache.Cached> cached = bypassCache ? Optional.empty() : cache.get(datasetId);
            if (cached.isPresent()) {
                DiskCache.Cached hit = cached.get();
                return fromPayload(Mode.CACHE, hit.bytes(), hit.url(), hit.retrievedAt());
            }
            Download download = client.download(datasetId);
            LoadedDataset live = fromPayload(Mode.LIVE, download.bytes(), download.url(), clock.instant());
            cache.put(datasetId, download.bytes(), download.url());
            return live;
        } catch (DataSourceException e) {
            log.warn("Live data is unavailable ({}): {}. Using the committed snapshot.", e.code(), e.getMessage());
            return fromSnapshot(true, List.of("live fetch failed: " + e.code()));
        }
    }

    private LoadedDataset fromPayload(Mode mode, byte[] payload, String url, Instant retrievedAt) {
        CleanResult cleaned = parseAndClean(payload, retrievedAt);
        Provenance prov = new Provenance(
                mode,
                false,
                props.datasetId(),
                url,
                retrievedAt,
                Manifest.sha256Hex(payload),
                Provenance.LICENCE,
                List.of());
        return loaded(cleaned, prov);
    }

    private LoadedDataset fromSnapshot(boolean degraded, List<String> notes) {
        Snapshot snapshot = snapshots.load();
        Manifest manifest = snapshot.manifest();
        CleanResult cleaned = parseAndClean(snapshot.bytes(), manifest.retrievedAt());
        Provenance prov = new Provenance(
                Mode.SNAPSHOT,
                degraded,
                manifest.datasetId(),
                manifest.url(),
                manifest.retrievedAt(),
                manifest.sha256(),
                manifest.licence(),
                notes);
        return loaded(cleaned, prov);
    }

    private static CleanResult parseAndClean(byte[] payload, Instant retrievedAt) {
        List<RawRow> rows = ResaleCsvParser.parse(payload);
        if (rows.isEmpty()) {
            throw new DataSourceException(Code.SCHEMA, "the payload has a header but no data rows");
        }
        CleanResult cleaned = ResaleCleaner.clean(rows, YearMonth.from(retrievedAt.atZone(SINGAPORE)));
        if (cleaned.sales().isEmpty()) {
            throw new DataSourceException(Code.SCHEMA, "none of the " + rows.size() + " rows is a valid sale");
        }
        return cleaned;
    }

    private static LoadedDataset loaded(CleanResult cleaned, Provenance prov) {
        log.info(
                "Loaded {} sales from {} ({}), retrieved {}: {} rows read, {} dropped{}",
                cleaned.sales().size(),
                prov.mode(),
                prov.degraded() ? "degraded" : "ok",
                prov.retrievedAt(),
                cleaned.report().rowsIn(),
                cleaned.report().dropped(),
                prov.degraded() ? ", " + prov.notes() : "");
        return new LoadedDataset(cleaned.sales(), prov, cleaned.report());
    }
}
