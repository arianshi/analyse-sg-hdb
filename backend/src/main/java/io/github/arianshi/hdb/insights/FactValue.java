package io.github.arianshi.hdb.insights;

/**
 * A number a fact states.
 *
 * @param value the number, as computed
 * @param unit what it is measured in
 * @param display the number as the statement prints it, e.g. "S$530,000"
 */
public record FactValue(double value, Unit unit, String display) {}
