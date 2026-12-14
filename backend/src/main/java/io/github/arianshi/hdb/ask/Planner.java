package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.analytics.Window;
import io.github.arianshi.hdb.data.Filters;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/** Turns an intent into the analyses to run, over the months the question asks about. */
public final class Planner {

    private Planner() {}

    /**
     * The months are the asked years, clipped to the data: from January of the first year (or the data's first month)
     * to December of the last year (or the last complete month). An unanswerable intent gets an empty plan.
     */
    public static Plan plan(Intent intent, Vocabulary vocab) {
        if (!intent.answerable()) {
            return new Plan(List.of());
        }
        Window window = window(intent, vocab);
        Filters filters = new Filters(
                intent.towns(), intent.flatTypes(), List.of(), List.of(), window.from(), window.to(), null, null);
        List<PlanStep> steps = new ArrayList<>();
        for (AnalysisKind kind : intent.analyses()) {
            steps.add(new PlanStep(kind, filters, window, intent.measure()));
        }
        return new Plan(steps);
    }

    static Window window(Intent intent, Vocabulary vocab) {
        YearMonth last = vocab.lastCompleteMonth();
        YearMonth from = intent.yearFrom() == null ? vocab.firstMonth() : YearMonth.of(intent.yearFrom(), 1);
        YearMonth to = intent.yearTo() == null ? last : YearMonth.of(intent.yearTo(), 12);
        if (to.isAfter(last)) {
            to = last;
        }
        if (from.isBefore(vocab.firstMonth())) {
            from = vocab.firstMonth();
        }
        return new Window(from, to);
    }
}
