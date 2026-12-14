package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.ingest.Provenance;
import java.time.Instant;

/**
 * Where the data behind an answer came from.
 *
 * @param mode how the data was obtained
 * @param degraded {@code true} when a live fetch failed and the snapshot stood in
 * @param retrievedAt when the data was fetched
 * @param rowsIn rows read
 * @param rowsOut rows kept
 */
public record DataNote(Provenance.Mode mode, boolean degraded, Instant retrievedAt, int rowsIn, int rowsOut) {}
