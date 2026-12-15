package io.github.arianshi.hdb.ask;

import java.util.List;

/** Works out what a question asks. */
public interface IntentParser {

    Intent parse(String question);

    /** The intent with where it came from, what it cost, and any warnings. The default is the offline reading. */
    default Parsed parseDetailed(String question) {
        return new Parsed(parse(question), "offline", null, 0, 0, List.of());
    }

    /**
     * An intent and its provenance.
     *
     * @param intent the reading of the question
     * @param provider who read it: offline, or the model's provider
     * @param model the model's name, or null
     * @param inputTokens tokens read by a model, or 0
     * @param outputTokens tokens written by a model, or 0
     * @param warnings things the user should know, such as a fallback to the offline reading
     */
    record Parsed(
            Intent intent,
            String provider,
            String model,
            int inputTokens,
            int outputTokens,
            List<String> warnings) {

        public Parsed {
            warnings = List.copyOf(warnings);
        }
    }
}
