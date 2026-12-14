package io.github.arianshi.hdb.analytics;

import java.time.YearMonth;

/**
 * A span of months, both ends inclusive.
 *
 * @param from first month
 * @param to last month
 */
public record Window(YearMonth from, YearMonth to) {}
