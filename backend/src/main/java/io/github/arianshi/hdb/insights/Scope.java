package io.github.arianshi.hdb.insights;

/**
 * What a fact is about. A null field means all of it.
 *
 * @param town the town, or null for every town
 * @param flatType the flat type, or null for every flat type
 */
public record Scope(String town, String flatType) {

    public static final Scope ALL = new Scope(null, null);
}
