package io.github.arianshi.hdb.data;

/**
 * Sales grouped by years of lease left when they were sold.
 *
 * @param loYears fewest years of lease left in the band (inclusive)
 * @param hiYears most years of lease left in the band (exclusive)
 * @param medianPsm median price per sqm in S$
 * @param n number of sales
 */
public record LeaseBin(int loYears, int hiYears, Double medianPsm, long n) {}
