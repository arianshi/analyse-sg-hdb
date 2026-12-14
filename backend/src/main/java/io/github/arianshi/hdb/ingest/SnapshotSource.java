package io.github.arianshi.hdb.ingest;

/** Supplies the dataset snapshot the application falls back on when live data is off or unavailable. */
@FunctionalInterface
public interface SnapshotSource {

    /** The snapshot with its manifest. */
    Snapshot load();
}
