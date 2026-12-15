package io.github.arianshi.hdb.support;

import io.github.arianshi.hdb.ask.FakeLlmClient;
import io.github.arianshi.hdb.ask.LlmClient;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Puts a scripted model in place of Claude for the tests that import it. */
@TestConfiguration(proxyBeanMethods = false)
public class FakeLlmConfig {

    public static final FakeLlmClient FAKE = new FakeLlmClient();

    @Bean
    LlmClient fakeLlm() {
        return FAKE;
    }
}
