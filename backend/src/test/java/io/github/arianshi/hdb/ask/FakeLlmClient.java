package io.github.arianshi.hdb.ask;

import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.json.JsonMapper;

/** A scripted model. Each test sets what it answers for each task; the default writes a faithful draft. */
public final class FakeLlmClient implements LlmClient {

    static final String INTENT_AMK = "{\"answerable\":true,\"towns\":[\"ANG MO KIO\"],\"analyses\":[\"TREND\"],\"measure\":\"PRICE\"}";
    private static final Pattern FACT = Pattern.compile("(?m)^(F\\d+): (.*)$");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private Function<LlmRequest, LlmReply> handler = FakeLlmClient::faithful;

    public void answerWith(Function<LlmRequest, LlmReply> handler) {
        this.handler = handler;
    }

    public void reset() {
        this.handler = FakeLlmClient::faithful;
    }

    @Override
    public LlmReply complete(LlmRequest request) {
        return handler.apply(request);
    }

    @Override
    public String provider() {
        return "fake";
    }

    @Override
    public String model() {
        return "fake-1";
    }

    /** An intent reply, with ten tokens read and five written. */
    public static LlmReply intent(String json) {
        return new LlmReply(json, 10, 5);
    }

    /** A draft that states every fact exactly, each sentence citing its own fact. Reads 100 tokens, writes 50. */
    public static LlmReply faithful(LlmRequest request) {
        if (request.task().equals("intent")) {
            return intent(INTENT_AMK);
        }
        return draftOf(request.prompt(), s -> s);
    }

    /** The same draft, with each statement rewritten by {@code edit}. */
    public static LlmReply draftOf(String prompt, Function<String, String> edit) {
        var claims = JSON.createArrayNode();
        Matcher m = FACT.matcher(prompt);
        while (m.find()) {
            var claim = JSON.createObjectNode();
            claim.put("text", edit.apply(m.group(2)));
            claim.putArray("facts").add(m.group(1));
            claims.add(claim);
        }
        var root = JSON.createObjectNode();
        root.set("claims", claims);
        return new LlmReply(root.toString(), 100, 50);
    }
}
