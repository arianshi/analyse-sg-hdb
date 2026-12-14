package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.analytics.Series;
import io.github.arianshi.hdb.analytics.TrendService;
import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.data.DatasetState;
import io.github.arianshi.hdb.data.GroupBy;
import io.github.arianshi.hdb.insights.Fact;
import io.github.arianshi.hdb.insights.Unit;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * The staged answer to a question: understand, plan, compute, draft, verify, publish. Each stage reports what it found,
 * so the user can watch the answer being built. A draft that fails verification is never published.
 */
@Component
@Profile("!refresh-snapshot")
public class AskPipeline {

    private static final int CHART_TOP = 8;
    private static final String PROVIDER = "offline";

    private final IntentParser parser;
    private final FactComputer computer;
    private final DataService data;
    private final TrendService trends;

    public AskPipeline(IntentParser parser, FactComputer computer, DataService data, TrendService trends) {
        this.parser = parser;
        this.computer = computer;
        this.data = data;
        this.trends = trends;
    }

    /** Answers a question, reporting each stage to {@code emit} as it happens. */
    public AskResult run(String question, Consumer<AskEvent> emit) {
        Stages stages = new Stages(emit);
        DatasetState state = data.current();
        Vocabulary vocab = Vocabulary.from(state.meta(), state.lastCompleteMonth());
        DataNote note = new DataNote(
                state.prov().mode(),
                state.prov().degraded(),
                state.prov().retrievedAt(),
                state.dq().rowsIn(),
                state.dq().rowsOut());

        Intent intent = parser.parse(question);
        stages.report("understand", describe(intent), Map.of("answerable", intent.answerable(), "analyses", intent.analyses().toString()));
        if (!intent.answerable()) {
            stages.report("publish", "No answer: " + intent.reason(), Map.of());
            return result(RunStatus.CANNOT_ANSWER, question, intent, List.of(), null, null, List.of(), note, intent.reason(), List.of());
        }

        Plan plan = io.github.arianshi.hdb.ask.Planner.plan(intent, vocab);
        stages.report("plan", plan.steps().size() + " analyses planned", Map.of("steps", plan.steps().size()));

        List<Fact> facts = computer.compute(plan);
        stages.report("compute", facts.size() + " facts computed", Map.of("facts", facts.size()));
        if (facts.isEmpty()) {
            stages.report("publish", "No answer: no sales match that selection", Map.of());
            return result(RunStatus.CANNOT_ANSWER, question, intent, List.of(), null, null, List.of(), note,
                    "No sales match that selection", List.of());
        }

        Draft draft = TemplateComposer.compose(facts);
        stages.report("draft", draft.claims().size() + " sentences drafted", Map.of("sentences", draft.claims().size()));

        Verification verification = new Verifier(new HashSet<>(vocab.towns())).verify(draft, facts);
        stages.report("verify", verification.passed() ? "Every number matches its facts" : "Verification failed",
                Map.of("passed", verification.passed(), "issues", verification.issues().size()));
        if (!verification.passed()) {
            return result(RunStatus.FAILED, question, intent, facts, draft, verification, List.of(), note,
                    "The draft failed verification and was not published.", List.of(verification.feedback(6)));
        }

        stages.report("publish", "Answer published", Map.of());
        return result(RunStatus.COMPLETED, question, intent, facts, draft, verification, charts(plan), note, null, List.of());
    }

    private List<Series> charts(Plan plan) {
        List<Series> out = new ArrayList<>();
        for (PlanStep step : plan.steps()) {
            if (step.kind() != AnalysisKind.TREND) {
                continue;
            }
            GroupBy groupBy = step.filters().towns().size() > 1 ? GroupBy.TOWN : GroupBy.NONE;
            out.addAll(trends.trend(step.filters(), step.measure().metric(), groupBy, CHART_TOP));
        }
        return out;
    }

    private static String describe(Intent intent) {
        if (!intent.answerable()) {
            return "Not answerable from the data";
        }
        String towns = intent.towns().isEmpty() ? "all towns" : String.join(", ", intent.towns());
        return "Asking about " + towns + ": " + intent.analyses().size() + " analysis(es)";
    }

    private static AskResult result(
            RunStatus status,
            String question,
            Intent intent,
            List<Fact> facts,
            Draft draft,
            Verification verification,
            List<Series> charts,
            DataNote note,
            String reason,
            List<String> warnings) {
        return new AskResult(
                status,
                question,
                intent,
                facts,
                draft,
                verification,
                charts,
                note,
                PROVIDER,
                null,
                null,
                null,
                warnings,
                reason);
    }

    /** Numbers the events of one run and hands them on. */
    private static final class Stages {
        private final Consumer<AskEvent> emit;
        private int seq;

        Stages(Consumer<AskEvent> emit) {
            this.emit = emit;
        }

        void report(String stage, String message, Map<String, Object> data) {
            Map<String, Object> copy = new LinkedHashMap<>(data);
            emit.accept(new AskEvent(++seq, stage, message, copy, Instant.now()));
        }
    }
}
