package io.github.arianshi.hdb.data;

import io.github.arianshi.hdb.ingest.DqReport;
import io.github.arianshi.hdb.ingest.Provenance;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;

/**
 * The dataset the application is serving: where it came from, what cleaning did, what it holds, and which month is
 * complete.
 *
 * @param prov where the data came from
 * @param dq what cleaning dropped or noted
 * @param meta what the stored data holds
 * @param latestMonthPartial {@code true} when the latest month is the one still in progress
 * @param lastCompleteMonth the latest month whose sales are whole; the basis for year-on-year changes and rankings
 * @param loadedAt when this state was loaded into the database
 */
public record DatasetState(
        Provenance prov,
        DqReport dq,
        MetaInfo meta,
        boolean latestMonthPartial,
        YearMonth lastCompleteMonth,
        Instant loadedAt) {

    private static final ZoneId SINGAPORE = ZoneId.of("Asia/Singapore");

    /**
     * The state for a dataset. The latest month is partial when it is the month the data was retrieved in, in
     * Singapore; a sale in that month is only part of the month.
     */
    public static DatasetState of(Provenance prov, DqReport dq, MetaInfo meta, Instant loadedAt) {
        YearMonth retrievalMonth = YearMonth.from(prov.retrievedAt().atZone(SINGAPORE));
        boolean partial = meta.latestMonth().equals(retrievalMonth);
        YearMonth lastComplete = partial ? meta.latestMonth().minusMonths(1) : meta.latestMonth();
        return new DatasetState(prov, dq, meta, partial, lastComplete, loadedAt);
    }
}
