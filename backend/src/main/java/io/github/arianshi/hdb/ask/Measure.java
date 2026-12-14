package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.analytics.Metric;

/** What a question asks about: the price, or the price per square metre. */
public enum Measure {
    PRICE(Metric.MEDIAN_PRICE),
    PRICE_PER_SQM(Metric.MEDIAN_PSM);

    private final Metric metric;

    Measure(Metric metric) {
        this.metric = metric;
    }

    public Metric metric() {
        return metric;
    }
}
