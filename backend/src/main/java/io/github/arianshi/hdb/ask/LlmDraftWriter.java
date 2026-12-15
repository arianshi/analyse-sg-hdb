package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.insights.Fact;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asks a model to write the answer from the facts, and to rewrite it when verification fails. The model only sees facts
 * it may cite; what it writes is checked by the verifier before anything is published.
 */
public final class LlmDraftWriter {

    static final String SYSTEM = """
            You write short answers about Singapore HDB resale prices. Use only the facts given, and cite the fact ids
            (F1, F2, ...) that each sentence is built from. Reply with JSON only, in the form
            {"claims":[{"text":"...","facts":["F1"]}]}. Do not add numbers, years, towns or direction words that the
            cited facts do not state.
            """;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** A draft and what writing it cost. */
    public record Written(Draft draft, int inputTokens, int outputTokens) {}

    private final LlmClient client;

    public LlmDraftWriter(LlmClient client) {
        this.client = client;
    }

    public String provider() {
        return client.provider();
    }

    public String model() {
        return client.model();
    }

    public Written draft(List<Fact> facts) {
        return ask("draft", factLines(facts) + "\nWrite the answer to the question these facts respond to.");
    }

    public Written revise(List<Fact> facts, Draft previous, Verification verification) {
        return ask("revise", factLines(facts)
                + "\nThe previous answer failed verification:\n" + verification.feedback(6)
                + "\nWrite it again, fixing exactly those problems.");
    }

    private Written ask(String task, String prompt) {
        LlmReply reply = client.complete(new LlmRequest(task, SYSTEM, prompt, 2000));
        return new Written(
                new Draft(parse(reply.text()), "llm:" + client.provider()),
                reply.inputTokens(),
                reply.outputTokens());
    }

    static String factLines(List<Fact> facts) {
        StringBuilder out = new StringBuilder("Facts:\n");
        for (Fact f : facts) {
            out.append(f.id()).append(": ").append(f.statement()).append('\n');
        }
        return out.toString();
    }

    static List<Claim> parse(String text) {
        JsonNode claims = JSON.readTree(LlmIntentParser.stripFences(text)).path("claims");
        if (!claims.isArray() || claims.isEmpty()) {
            throw new IllegalStateException("the draft has no claims");
        }
        List<Claim> out = new ArrayList<>();
        for (JsonNode c : claims) {
            List<String> ids = new ArrayList<>();
            c.path("facts").forEach(id -> ids.add(id.asText()));
            out.add(new Claim(c.path("text").asText(), ids));
        }
        return out;
    }
}
