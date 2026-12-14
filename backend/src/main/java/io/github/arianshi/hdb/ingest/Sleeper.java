package io.github.arianshi.hdb.ingest;

import io.github.arianshi.hdb.ingest.DataSourceException.Code;
import java.time.Duration;

/** Waits between retries. A seam so tests can record the waits instead of sitting through them. */
@FunctionalInterface
public interface Sleeper {

    void sleep(Duration duration);

    /**
     * Really waits, on the calling thread. If the thread is interrupted the wait ends with a
     * {@link DataSourceException} ({@link Code#UNAVAILABLE}) and the interrupt flag stays set, so a shutdown is not
     * held up by a retry loop and the loader still falls back to the snapshot.
     */
    static Sleeper system() {
        return duration -> {
            try {
                Thread.sleep(duration);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new DataSourceException(Code.UNAVAILABLE, "interrupted while waiting to retry", e);
            }
        };
    }
}
