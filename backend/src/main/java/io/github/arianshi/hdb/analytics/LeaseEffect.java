package io.github.arianshi.hdb.analytics;

import io.github.arianshi.hdb.data.LeaseBin;
import java.util.List;

/**
 * How price per sqm moves with the years of lease left.
 *
 * @param bins the bands of remaining lease, shortest first
 * @param correlation correlation of remaining lease with price per sqm across the sales; null with too few sales
 */
public record LeaseEffect(List<LeaseBin> bins, Double correlation) {

    public LeaseEffect {
        bins = List.copyOf(bins);
    }
}
