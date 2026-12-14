package io.github.arianshi.hdb.ask;

import java.time.Instant;
import java.util.Map;

/**
 * One step of an Ask run, as the pipeline reports it.
 *
 * @param seq the order of the event within its run, from 1
 * @param stage the stage: understand, plan, compute, draft, verify or publish
 * @param message a sentence for the user
 * @param data what the stage found, for the detail view
 * @param at when it happened
 */
public record AskEvent(int seq, String stage, String message, Map<String, Object> data, Instant at) {

    public AskEvent {
        data = Map.copyOf(data);
    }
}
