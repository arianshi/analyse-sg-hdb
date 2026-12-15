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
import org.springframework.beans.factory.ObjectProvider;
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

    private final IntentParser parser;
    private final FactComputer computer;
    private final DataService data;
    private final TrendService trends;
    private final ObjectProvider<LlmDraftWriter> writers;

    public AskPipeline(
            IntentParser parser,
            FactComputer computer,
            DataService data,
            TrendService trends,
            ObjectProvider<LlmDraftWriter> writers) {
        this.parser = parser;
        this.computer = computer;
        this.data = data;
        this.trends = trends;
        this.writers = writers;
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

        IntentParser.Parsed parsed = parser.parseDetailed(question);
        Intent intent = parsed.intent();
        List<String> warnings = new ArrayList<>(parsed.warnings());
        int inputTokens = parsed.inputTokens();
        int outputTokens = parsed.outputTokens();
        String provider = parsed.provider();
        String model = parsed.model();
        stages.report("understand", describe(intent), Map.of("answerable", intent.answerable(), "analyses", intent.analyses().toString()));
        if (!intent.answerable()) {
            stages.report("publish", "No answer: " + intent.reason(), Map.of());
            return result(RunStatus.CANNOT_ANSWER, question, intent, List.of(), null, null, List.of(), note, intent.reason(),
                    warnings, provider, model, inputTokens, outputTokens);
        }

        Plan plan = Planner.plan(intent, vocab);
        stages.report("plan", plan.steps().size() + " analyses planned", Map.of("steps", plan.steps().size()));

        List<Fact> facts = computer.compute(plan);
        stages.report("compute", facts.size() + " facts computed", Map.of("facts", facts.size()));
        if (facts.isEmpty()) {
            stages.report("publish", "No answer: no sales match that selection", Map.of());
            return result(RunStatus.CANNOT_ANSWER, question, intent, List.of(), null, null, List.of(), note,
                    "No sales match that selection", warnings, provider, model, inputTokens, outputTokens);
        }

        Verifier verifier = new Verifier(new HashSet<>(vocab.towns()));
        Draft draft;
        Verification verification;
        LlmDraftWriter writer = writers.getIfAvailable();
        if (writer == null) {
            draft = TemplateComposer.compose(facts);
            stages.report("draft", draft.claims().size() + " sentences drafted", Map.of("sentences", draft.claims().size()));
            verification = verifier.verify(draft, facts);
        } else {
            provider = writer.provider();
            model = writer.model();
            try {
                LlmDraftWriter.Written first = writer.draft(facts);
                inputTokens += first.inputTokens();
                outputTokens += first.outputTokens();
                draft = first.draft();
                stages.report("draft", draft.claims().size() + " sentences drafted", Map.of("sentences", draft.claims().size()));
                verification = verifier.verify(draft, facts);
                if (!verification.passed()) {
                    stages.report("revise", "Rewriting after verification found problems", Map.of("issues", verification.issues().size()));
                    LlmDraftWriter.Written second = writer.revise(facts, draft, verification);
                    inputTokens += second.inputTokens();
                    outputTokens += second.outputTokens();
                    draft = second.draft();
                    verification = verifier.verify(draft, facts);
                }
                if (!verification.passed()) {
                    warnings.add("LLM draft failed verification twice; published the rule-based draft");
                    draft = new Draft(TemplateComposer.compose(facts).claims(), "template-fallback");
                    verification = verifier.verify(draft, facts);
                }
            } catch (RuntimeException e) {
                warnings.add("The model's draft was unusable (" + e.getClass().getSimpleName() + "); published the rule-based draft");
                draft = new Draft(TemplateComposer.compose(facts).claims(), "template-fallback");
                verification = verifier.verify(draft, facts);
            }
        }
        stages.report("verify", verification.passed() ? "Every number matches its facts" : "Verification failed",
                Map.of("passed", verification.passed(), "issues", verification.issues().size()));
        if (!verification.passed()) {
            return result(RunStatus.FAILED, question, intent, facts, draft, verification, List.of(), note,
                    "The draft failed verification and was not published.", List.of(verification.feedback(6)),
                    provider, model, inputTokens, outputTokens);
        }

        stages.report("publish", "Answer published", Map.of());
        return result(RunStatus.COMPLETED, question, intent, facts, draft, verification, charts(plan), note, null, warnings,
                provider, model, inputTokens, outputTokens);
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
            List<String> warnings,
            String provider,
            String model,
            int inputTokens,
            int outputTokens) {
        return new AskResult(
                status,
                question,
                intent,
                facts,
                draft,
                verification,
                charts,
                note,
                provider,
                model,
                inputTokens == 0 ? null : inputTokens,
                outputTokens == 0 ? null : outputTokens,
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
