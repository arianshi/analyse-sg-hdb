package io.github.arianshi.hdb.analytics;

import java.time.YearMonth;

/**
 * One month of a series.
 *
 * @param month the month
 * @param value the measure for the month, or null when there are no sales to measure
 * @param n number of sales in the month
 * @param partial {@code true} for the month still in progress
 */
public record Point(YearMonth month, Double value, long n, boolean partial) {}
