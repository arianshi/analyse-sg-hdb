package io.github.arianshi.hdb.data;

import java.time.YearMonth;

/**
 * Sales summarised over one group and one month.
 *
 * @param group the group's name, or {@code ALL} when the sales are not grouped
 * @param month the sale month
 * @param n number of sales
 * @param medianPrice median resale price in S$
 * @param medianPsm median price per sqm in S$
 */
public record MonthlyStat(String group, YearMonth month, long n, Double medianPrice, Double medianPsm) {}
