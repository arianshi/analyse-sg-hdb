package io.github.arianshi.hdb.analytics;

import java.util.List;

/**
 * Towns ranked on one measure for the current window, against the same months some years earlier.
 *
 * @param metric what the towns are ranked on
 * @param current the window the ranking is for
 * @param previous the earlier window it is compared with
 * @param minSample the fewest sales a town needs in a window to be ranked
 * @param towns the ranked towns, highest first
 */
public record Ranking(Metric metric, Window current, Window previous, int minSample, List<TownRank> towns) {

    public Ranking {
        towns = List.copyOf(towns);
    }
}
