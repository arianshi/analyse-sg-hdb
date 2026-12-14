package io.github.arianshi.hdb.web;

import io.github.arianshi.hdb.data.DatasetState;
import io.github.arianshi.hdb.ingest.DqReport;
import io.github.arianshi.hdb.ingest.Provenance;
import java.time.YearMonth;
import java.util.List;

/**
 * What the explorer needs to draw its filters and say where the data came from.
 *
 * @param towns every town
 * @param flatTypes every flat type
 * @param flatModels every flat model
 * @param storeyRanges every storey range, lowest first
 * @param firstMonth earliest sale month
 * @param latestMonth latest sale month
 * @param lastCompleteMonth latest month whose sales are whole
 * @param latestMonthPartial {@code true} when the latest month is still in progress
 * @param priceMin lowest resale price
 * @param priceMax highest resale price
 * @param rows number of stored sales
 * @param provenance where the data came from
 * @param dataQuality what cleaning dropped or noted
 */
public record MetaResponse(
        List<String> towns,
        List<String> flatTypes,
        List<String> flatModels,
        List<String> storeyRanges,
        YearMonth firstMonth,
        YearMonth latestMonth,
        YearMonth lastCompleteMonth,
        boolean latestMonthPartial,
        long priceMin,
        long priceMax,
        long rows,
        Provenance provenance,
        DqReport dataQuality) {

    public static MetaResponse of(DatasetState state) {
        var meta = state.meta();
        return new MetaResponse(
                meta.towns(),
                meta.flatTypes(),
                meta.flatModels(),
                meta.storeyRanges(),
                meta.firstMonth(),
                meta.latestMonth(),
                state.lastCompleteMonth(),
                state.latestMonthPartial(),
                meta.priceMin(),
                meta.priceMax(),
                meta.rows(),
                state.prov(),
                state.dq());
    }
}
