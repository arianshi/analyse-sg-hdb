package io.github.arianshi.hdb.insights;

/** What a number in a fact is measured in. */
public enum Unit {
    /** Singapore dollars. */
    SGD,
    /** Singapore dollars per square metre. */
    SGD_PER_SQM,
    /** A percentage. */
    PCT,
    /** A count of sales or of something else that is whole. */
    COUNT,
    /** A ratio, such as a correlation. */
    RATIO,
    /** Years of lease, or a storey number. */
    YEARS
}
