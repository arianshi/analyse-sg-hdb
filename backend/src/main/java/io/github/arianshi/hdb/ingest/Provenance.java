package io.github.arianshi.hdb.ingest;

import java.time.Instant;
import java.util.List;

/**
 * Where a loaded dataset came from; it travels with every number derived from the data.
 *
 * @param mode how the data was obtained
 * @param degraded {@code true} when live data was wanted but the committed snapshot had to stand in
 * @param datasetId the Data.gov.sg dataset id
 * @param url the stable poll-download URL the data came from, never the short-lived signed file URL
 * @param retrievedAt when the data was fetched from Data.gov.sg, not when it was read from disk
 * @param sha256 hex SHA-256 of the payload the rows were read from: the CSV for live and cache, the gzip file for the
 *     snapshot
 * @param licence the licence to quote wherever the data is used
 * @param notes plain-language remarks, such as why the data is degraded
 */
public record Provenance(
        Mode mode,
        boolean degraded,
        String datasetId,
        String url,
        Instant retrievedAt,
        String sha256,
        String licence,
        List<String> notes) {

    /** The licence of the HDB resale dataset. */
    public static final String LICENCE = "Singapore Open Data Licence v1.0";

    /** How a dataset was obtained. */
    public enum Mode {
        /** Downloaded from Data.gov.sg just now. */
        LIVE,
        /** Read from the disk cache of an earlier download. */
        CACHE,
        /** Read from the snapshot committed with the application. */
        SNAPSHOT
    }

    public Provenance {
        notes = List.copyOf(notes);
    }
}
