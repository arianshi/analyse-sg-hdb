package io.github.arianshi.hdb.ask;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads a question with a model, then checks the reading against the data's names. A reading that names something the
 * data does not have, or that cannot be read, falls back to the rule-based reading and says so.
 */
public final class LlmIntentParser implements IntentParser {

    static final String SYSTEM = """
            Turn a question about Singapore HDB resale prices into JSON with the keys: answerable (boolean), reason
            (string or null), towns (array of town names), flatTypes (array such as "4 ROOM"), yearFrom and yearTo
            (integers or null), measure ("PRICE" or "PRICE_PER_SQM"), analyses (array of TREND, TOP_TOWNS,
            CHEAPEST_TOWNS, RISERS, COMPARE, LEASE, STOREY, ANOMALIES, RECORD). Reply with JSON only.
            """;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final LlmClient client;
    private final IntentParser rules;
    private final Supplier<Vocabulary> vocabulary;

    public LlmIntentParser(LlmClient client, IntentParser rules, Supplier<Vocabulary> vocabulary) {
        this.client = client;
        this.rules = rules;
        this.vocabulary = vocabulary;
    }

    @Override
    public Intent parse(String question) {
        return parseDetailed(question).intent();
    }

    @Override
    public Parsed parseDetailed(String question) {
        LlmReply reply;
        try {
            reply = client.complete(new LlmRequest("intent", SYSTEM, question, 600));
        } catch (RuntimeException e) {
            return fallback(question, "The model could not be reached; used the rule-based reading.");
        }
        try {
            Vocabulary vocab = vocabulary.get();
            JsonNode n = JSON.readTree(stripFences(reply.text()));
            List<String> towns = new ArrayList<>();
            for (String name : strings(n.path("towns"))) {
                String upper = name.toUpperCase(Locale.ROOT);
                String resolved = vocab.aliases().getOrDefault(upper, upper);
                if (!vocab.towns().contains(resolved)) {
                    return fallback(question, "The model named an unknown town (" + name + "); used the rule-based reading.");
                }
                towns.add(resolved);
            }
            List<String> flatTypes = new ArrayList<>();
            for (String type : strings(n.path("flatTypes"))) {
                String upper = type.toUpperCase(Locale.ROOT);
                if (!vocab.flatTypes().contains(upper)) {
                    return fallback(question, "The model named an unknown flat type (" + type + "); used the rule-based reading.");
                }
                flatTypes.add(upper);
            }
            List<AnalysisKind> analyses = new ArrayList<>();
            for (String a : strings(n.path("analyses"))) {
                analyses.add(AnalysisKind.valueOf(a.toUpperCase(Locale.ROOT)));
            }
            if (analyses.isEmpty()) {
                analyses.add(AnalysisKind.TREND);
            }
            Intent intent = new Intent(
                    n.path("answerable").asBoolean(true),
                    n.path("reason").isNull() ? null : n.path("reason").asText(null),
                    towns,
                    flatTypes,
                    n.path("yearFrom").isInt() ? n.path("yearFrom").asInt() : null,
                    n.path("yearTo").isInt() ? n.path("yearTo").asInt() : null,
                    Measure.valueOf(n.path("measure").asText("PRICE").toUpperCase(Locale.ROOT)),
                    analyses);
            return new Parsed(intent, client.provider(), client.model(), reply.inputTokens(), reply.outputTokens(), List.of());
        } catch (RuntimeException e) {
            return fallback(question, "The model's reading could not be used; used the rule-based reading.");
        }
    }

    private Parsed fallback(String question, String warning) {
        return new Parsed(rules.parse(question), "offline", null, 0, 0, List.of(warning));
    }

    private static List<String> strings(JsonNode array) {
        List<String> out = new ArrayList<>();
        if (array.isArray()) {
            array.forEach(item -> out.add(item.asText()));
        }
        return out;
    }

    /** Models sometimes wrap JSON in a code fence; the fence is not part of the answer. */
    static String stripFences(String text) {
        String t = text.strip();
        if (t.startsWith("```")) {
            t = t.replaceFirst("^```(json)?", "").replaceFirst("```$", "").strip();
        }
        return t;
    }
}
