package io.github.arianshi.hdb.analytics;

import java.time.YearMonth;

/**
 * The headline numbers for a selection. Every nullable value is null when the selection has too few sales to say.
 *
 * @param transactions number of sales
 * @param medianPrice median resale price in S$
 * @param medianPsm median price per sqm in S$
 * @param yoyPct median price change against the twelve months before, in percent
 * @param latestMonth latest month the selection covers, or null when nothing matches
 * @param latestMonthPartial {@code true} when that month is the one still in progress
 */
public record Summary(
        long transactions,
        Double medianPrice,
        Double medianPsm,
        Double yoyPct,
        YearMonth latestMonth,
        boolean latestMonthPartial) {}
