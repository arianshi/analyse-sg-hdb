package io.github.arianshi.hdb.ask;

/**
 * A model's answer.
 *
 * @param text the text it wrote
 * @param inputTokens tokens it read
 * @param outputTokens tokens it wrote
 */
public record LlmReply(String text, int inputTokens, int outputTokens) {}
