package io.github.arianshi.hdb.data;

/**
 * Sales grouped by storey range.
 *
 * @param storeyRange the storey range, e.g. "10 TO 12"
 * @param storeyMid the middle storey of the range
 * @param medianPsm median price per sqm in S$
 * @param n number of sales
 */
public record StoreyStat(String storeyRange, double storeyMid, Double medianPsm, long n) {}
