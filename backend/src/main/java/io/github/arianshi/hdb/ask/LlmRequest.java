package io.github.arianshi.hdb.ask;

/**
 * One request to a model.
 *
 * @param task what it is for: intent, draft or revise
 * @param system the instructions
 * @param prompt the question or facts
 * @param maxTokens the most the model may write
 */
public record LlmRequest(String task, String system, String prompt, int maxTokens) {}
