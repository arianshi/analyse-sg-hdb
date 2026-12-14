package io.github.arianshi.hdb.insights;

import io.github.arianshi.hdb.analytics.Metric;
import io.github.arianshi.hdb.data.Filters;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/** The standard set of insights for a selection, in reading order. A fact the data cannot support is left out. */
@Service
@Profile("!refresh-snapshot")
public class InsightService {

    private final FactFactory facts;

    public InsightService(FactFactory facts) {
        this.facts = facts;
    }

    public List<Fact> insights(Filters f) {
        return Stream.<Optional<Fact>>of(
                        facts.growth("yoy", f, Metric.MEDIAN_PRICE, 12, 1),
                        facts.growth("growth-5y", f, Metric.MEDIAN_PRICE, 12, 5),
                        facts.topTowns("top-towns", f, Metric.MEDIAN_PRICE, 12, 3, true),
                        facts.topTowns("cheapest-towns", f, Metric.MEDIAN_PRICE, 12, 3, false),
                        facts.risers("risers-5y", f, Metric.MEDIAN_PSM, 12, 5, 3),
                        facts.lease("lease-effect", f),
                        facts.storey("storey-premium", f),
                        facts.anomalies("anomalies", f),
                        facts.record("record-sale", f))
                .flatMap(Optional::stream)
                .toList();
    }
}
