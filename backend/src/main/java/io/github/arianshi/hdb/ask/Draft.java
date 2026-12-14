package io.github.arianshi.hdb.ask;

import java.util.List;

/**
 * An answer before it is published.
 *
 * @param claims the sentences, in order
 * @param source who wrote it: {@code offline-template}, {@code llm:<provider>} or {@code template-fallback}
 */
public record Draft(List<Claim> claims, String source) {

    public Draft {
        claims = List.copyOf(claims);
    }
}
