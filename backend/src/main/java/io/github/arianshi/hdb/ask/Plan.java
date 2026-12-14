package io.github.arianshi.hdb.ask;

import java.util.List;

/**
 * The steps that answer a question, in order.
 *
 * @param steps one step per analysis
 */
public record Plan(List<PlanStep> steps) {

    public Plan {
        steps = List.copyOf(steps);
    }
}
