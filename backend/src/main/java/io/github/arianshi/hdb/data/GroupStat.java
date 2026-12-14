package io.github.arianshi.hdb.data;

/**
 * Sales summarised over one group, such as a town or the whole selection.
 *
 * @param group the group's name, or {@code ALL} when the sales are not grouped
 * @param n number of sales
 * @param medianPrice median resale price in S$, or {@code null} when there are no sales
 * @param medianPsm median price per sqm in S$, or {@code null} when there are no sales
 */
public record GroupStat(String group, long n, Double medianPrice, Double medianPsm) {}
