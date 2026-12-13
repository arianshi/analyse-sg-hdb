package io.github.arianshi.hdb.ingest;

import java.time.YearMonth;

/**
 * One cleaned resale transaction. The labels are normalised by {@link ResaleCleaner}; the last four components
 * are derived from the others.
 *
 * @param storeyMid midpoint of {@code storeyRange}, e.g. 11.0 for "10 TO 12"
 * @param remainingLeaseMonths months of lease left at the sale, or {@code null} when the source has no usable value
 * @param pricePerSqm {@code resalePrice / floorAreaSqm}
 * @param flatAge year of the sale minus {@code leaseCommenceYear}
 */
public record Sale(
        YearMonth month,
        String town,
        String flatType,
        String block,
        String streetName,
        String storeyRange,
        double storeyMid,
        double floorAreaSqm,
        String flatModel,
        int leaseCommenceYear,
        Integer remainingLeaseMonths,
        long resalePrice,
        double pricePerSqm,
        int flatAge) {}
