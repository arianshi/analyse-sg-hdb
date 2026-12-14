package io.github.arianshi.hdb.data;

/**
 * One band of a price histogram.
 *
 * @param lo lowest price in the band, in S$ (inclusive)
 * @param hi highest price in the band, in S$ (exclusive, except for the last band)
 * @param count number of sales in the band
 */
public record Bin(long lo, long hi, long count) {}
