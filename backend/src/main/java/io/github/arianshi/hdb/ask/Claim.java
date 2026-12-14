package io.github.arianshi.hdb.ask;

import java.util.List;

/**
 * One sentence of an answer, with the facts it says it comes from.
 *
 * @param text the sentence
 * @param factIds the ids of the facts it is built from
 */
public record Claim(String text, List<String> factIds) {

    public Claim {
        factIds = List.copyOf(factIds);
    }
}
