package io.github.arianshi.hdb.analytics;

import java.util.List;

/**
 * One line of a trend.
 *
 * @param name {@code All}, or the town or flat type the line is for
 * @param points the months, oldest first
 */
public record Series(String name, List<Point> points) {

    public Series {
        points = List.copyOf(points);
    }
}
