package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.analytics.Window;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.insights.Fact;
import io.github.arianshi.hdb.insights.FactFactory;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Runs each step of a plan through the fact factory, and numbers the facts F1, F2, ... in step order. */
@Component
@Profile("!refresh-snapshot")
public class FactComputer {

    private static final int TOP = 3;
    private static final int RISERS_YEARS_BACK = 1;

    private final FactFactory facts;

    public FactComputer(FactFactory facts) {
        this.facts = facts;
    }

    public List<Fact> compute(Plan plan) {
        List<Fact> out = new ArrayList<>();
        for (PlanStep step : plan.steps()) {
            Filters f = step.filters();
            Window w = step.window();
            var metric = step.measure().metric();
            int months = (int) ChronoUnit.MONTHS.between(w.from(), w.to()) + 1;
            List<Optional<Fact>> produced =
                    switch (step.kind()) {
                        case TREND -> trend(step);
                        case COMPARE -> List.of(facts.compare("", f, metric, w, f.towns()));
                        case TOP_TOWNS -> List.of(facts.topTowns("", f, metric, months, TOP, true));
                        case CHEAPEST_TOWNS -> List.of(facts.topTowns("", f, metric, months, TOP, false));
                        case RISERS -> List.of(facts.risers("", f, metric, months, RISERS_YEARS_BACK, TOP));
                        case LEASE -> List.of(facts.lease("", f));
                        case STOREY -> List.of(facts.storey("", f));
                        case ANOMALIES -> List.of(facts.anomalies("", f));
                        case RECORD -> List.of(facts.record("", f));
                    };
            for (Optional<Fact> fact : produced) {
                fact.ifPresent(x -> out.add(renumbered(x, out.size() + 1)));
            }
        }
        return out;
    }

    /** One trend fact for the whole selection, or one for each town named. */
    private List<Optional<Fact>> trend(PlanStep step) {
        List<Optional<Fact>> out = new ArrayList<>();
        if (step.filters().towns().size() <= 1) {
            out.add(facts.trendChange("", step.filters(), step.measure().metric(), step.window()));
            return out;
        }
        for (String town : step.filters().towns()) {
            Filters one = new Filters(
                    List.of(town),
                    step.filters().flatTypes(),
                    List.of(),
                    List.of(),
                    step.filters().from(),
                    step.filters().to(),
                    null,
                    null);
            out.add(facts.trendChange("", one, step.measure().metric(), step.window()));
        }
        return out;
    }

    private static Fact renumbered(Fact f, int n) {
        return new Fact(
                "F" + n,
                f.kind(),
                f.statement(),
                f.values(),
                f.scope(),
                f.period(),
                f.sources(),
                f.caveats(),
                f.importance());
    }
}
