package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.analytics.Series;
import io.github.arianshi.hdb.insights.Fact;
import java.util.List;

/**
 * The outcome of an Ask run.
 *
 * @param status how the run ended
 * @param question the question as asked
 * @param intent what the question was understood to ask
 * @param facts the computed facts the answer is built from
 * @param report the answer, when it was published
 * @param verification the check the answer passed or failed
 * @param charts the trend lines that support the answer
 * @param data where the data came from
 * @param provider the model or method that wrote the answer
 * @param model the model's name, or null for a method with none
 * @param inputTokens tokens sent to a model, or null
 * @param outputTokens tokens a model wrote, or null
 * @param warnings things the user should know, such as a failed verification
 * @param reason why the question was not answered, when it was not
 */
public record AskResult(
        RunStatus status,
        String question,
        Intent intent,
        List<Fact> facts,
        Draft report,
        Verification verification,
        List<Series> charts,
        DataNote data,
        String provider,
        String model,
        Integer inputTokens,
        Integer outputTokens,
        List<String> warnings,
        String reason) {

    public AskResult {
        facts = List.copyOf(facts);
        charts = List.copyOf(charts);
        warnings = List.copyOf(warnings);
    }
}
