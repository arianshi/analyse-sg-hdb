package io.github.arianshi.hdb.data;

/** How a trend is split into series. */
public enum GroupBy {
    /** One series for all the sales. */
    NONE,
    /** One series per town. */
    TOWN,
    /** One series per flat type. */
    FLAT_TYPE
}
