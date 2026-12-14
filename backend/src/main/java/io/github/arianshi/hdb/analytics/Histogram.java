package io.github.arianshi.hdb.analytics;

import io.github.arianshi.hdb.data.Bin;
import java.util.List;

/**
 * How the sales spread over price.
 *
 * @param bins the bands, lowest price first
 * @param total number of sales in all the bands
 */
public record Histogram(List<Bin> bins, long total) {

    public Histogram {
        bins = List.copyOf(bins);
    }
}
