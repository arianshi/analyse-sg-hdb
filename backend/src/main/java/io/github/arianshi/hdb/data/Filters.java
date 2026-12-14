package io.github.arianshi.hdb.data;

import java.time.YearMonth;
import java.util.List;
import java.util.Locale;

/**
 * What the explorer and the insights narrow the sales down by. An empty list, or a missing bound, means no restriction.
 * Labels are normalised to the data's form (trimmed, single spaces, upper case), so "Ang Mo Kio" matches "ANG MO KIO".
 *
 * @param towns towns to keep
 * @param flatTypes flat types to keep, e.g. "4 ROOM"
 * @param flatModels flat models to keep
 * @param storeyRanges storey ranges to keep, e.g. "01 TO 03"
 * @param from first month kept, inclusive
 * @param to last month kept, inclusive
 * @param priceMin lowest resale price kept, in S$
 * @param priceMax highest resale price kept, in S$
 */
public record Filters(
        List<String> towns,
        List<String> flatTypes,
        List<String> flatModels,
        List<String> storeyRanges,
        YearMonth from,
        YearMonth to,
        Long priceMin,
        Long priceMax) {

    public Filters {
        towns = normalise(towns);
        flatTypes = normalise(flatTypes);
        flatModels = normalise(flatModels);
        storeyRanges = normalise(storeyRanges);
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("from " + from + " is after to " + to);
        }
        if (priceMin != null && priceMin < 0) {
            throw new IllegalArgumentException("priceMin must not be negative");
        }
        if (priceMax != null && priceMax < 0) {
            throw new IllegalArgumentException("priceMax must not be negative");
        }
        if (priceMin != null && priceMax != null && priceMin > priceMax) {
            throw new IllegalArgumentException("priceMin " + priceMin + " is above priceMax " + priceMax);
        }
    }

    /** No restriction at all: every sale. */
    public static Filters none() {
        return new Filters(List.of(), List.of(), List.of(), List.of(), null, null, null, null);
    }

    /** The same filters, with the months replaced. */
    public Filters withMonths(YearMonth first, YearMonth last) {
        return new Filters(towns, flatTypes, flatModels, storeyRanges, first, last, priceMin, priceMax);
    }

    private static List<String> normalise(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .map(v -> v.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT))
                .filter(v -> !v.isEmpty())
                .toList();
    }
}
