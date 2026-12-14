package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.insights.Fact;
import java.util.List;

/**
 * Writes an answer from the facts without a model: one sentence per fact, each citing that fact. The sentences are the
 * facts' own statements, so they verify by construction.
 */
public final class TemplateComposer {

    public static final String SOURCE = "offline-template";

    private TemplateComposer() {}

    public static Draft compose(List<Fact> facts) {
        return new Draft(facts.stream().map(f -> new Claim(f.statement(), List.of(f.id()))).toList(), SOURCE);
    }
}
