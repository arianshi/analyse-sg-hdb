package io.github.arianshi.hdb.data;

import java.time.YearMonth;
import java.util.List;

/**
 * What the stored data holds: the values the filters can offer, and the span it covers.
 *
 * @param towns every town, A to Z
 * @param flatTypes every flat type
 * @param flatModels every flat model
 * @param storeyRanges every storey range, from the lowest storey up
 * @param firstMonth earliest sale month
 * @param latestMonth latest sale month, which may be partial
 * @param priceMin lowest resale price
 * @param priceMax highest resale price
 * @param rows number of stored sales
 */
public record MetaInfo(
        List<String> towns,
        List<String> flatTypes,
        List<String> flatModels,
        List<String> storeyRanges,
        YearMonth firstMonth,
        YearMonth latestMonth,
        long priceMin,
        long priceMax,
        long rows) {

    public MetaInfo {
        towns = List.copyOf(towns);
        flatTypes = List.copyOf(flatTypes);
        flatModels = List.copyOf(flatModels);
        storeyRanges = List.copyOf(storeyRanges);
    }
}
