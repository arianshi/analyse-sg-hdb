package io.github.arianshi.hdb.ask;

import java.util.List;
import java.util.stream.Collectors;

/**
 * The outcome of checking a draft.
 *
 * @param passed {@code true} when no sentence has a problem
 * @param issues every problem found
 */
public record Verification(boolean passed, List<VerificationIssue> issues) {

    public Verification {
        issues = List.copyOf(issues);
    }

    /** The first {@code limit} problems as lines the writer can act on, or "" when the draft passed. */
    public String feedback(int limit) {
        return issues.stream()
                .limit(limit)
                .map(i -> "Sentence " + (i.claim() + 1) + ": " + i.type() + ": " + i.detail())
                .collect(Collectors.joining("\n"));
    }
}
