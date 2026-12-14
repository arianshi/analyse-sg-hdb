package io.github.arianshi.hdb.analytics;

/**
 * A town's place in the ranking.
 *
 * @param town the town
 * @param value the measure for the town in the current window
 * @param n number of sales in the current window
 * @param rank 1 for the highest value
 * @param previousRank the rank in the earlier window, or null when that window has too few sales for the town
 * @param changePct the change of the measure against the earlier window, in percent; null when there is no earlier value
 */
public record TownRank(String town, double value, long n, int rank, Integer previousRank, Double changePct) {}
