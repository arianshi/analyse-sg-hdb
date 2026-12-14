package io.github.arianshi.hdb.data;

import java.time.YearMonth;

/**
 * One sale as shown in the transactions table and the CSV export.
 *
 * @param month sale month
 * @param town town
 * @param flatType flat type
 * @param block block number
 * @param streetName street name
 * @param storeyRange storey range
 * @param floorAreaSqm floor area in sqm
 * @param flatModel flat model
 * @param leaseCommenceYear year the lease started
 * @param remainingLeaseMonths months of lease left at the sale, or null when unknown
 * @param resalePrice resale price in S$
 * @param pricePerSqm price per sqm in S$
 */
public record SaleRow(
        YearMonth month,
        String town,
        String flatType,
        String block,
        String streetName,
        String storeyRange,
        double floorAreaSqm,
        String flatModel,
        int leaseCommenceYear,
        Integer remainingLeaseMonths,
        long resalePrice,
        double pricePerSqm) {}
