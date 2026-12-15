package io.github.arianshi.hdb.ask;

/** A language model that can write intents and drafts. Implementations are the only code that talks to a provider. */
public interface LlmClient {

    LlmReply complete(LlmRequest request);

    String provider();

    String model();
}
