package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.AppProperties;
import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.data.DatasetState;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Wiring for the Ask pipeline: its runs, its executor and its intent parser. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@Profile("!refresh-snapshot")
class AskConfig {

    /** Each run gets a virtual thread, so a slow answer does not hold a platform thread. */
    @Bean
    Executor askExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @Bean
    AskRunStore askRunStore(AppProperties props) {
        return new AskRunStore(props.ask().maxRuns());
    }

    /** The vocabulary is read at each question, so a refresh of the data is picked up without a restart. */
    @Bean
    IntentParser intentParser(DataService data, ObjectProvider<LlmClient> llm) {
        IntentParser rules = new RuleBasedIntentParser(() -> vocabulary(data));
        LlmClient client = llm.getIfAvailable();
        return client == null ? rules : new LlmIntentParser(client, rules, () -> vocabulary(data));
    }

    /** Claude writes drafts only when an API key is configured; otherwise there is no writer and the template answers. */
    @Bean
    @ConditionalOnExpression("'${app.ask.anthropic-api-key:}' != ''")
    LlmClient anthropicLlmClient(AppProperties props) {
        return new AnthropicLlmClient(props);
    }

    @Bean
    @ConditionalOnBean(LlmClient.class)
    LlmDraftWriter llmDraftWriter(LlmClient client) {
        return new LlmDraftWriter(client);
    }

    private static Vocabulary vocabulary(DataService data) {
        DatasetState state = data.current();
        return Vocabulary.from(state.meta(), state.lastCompleteMonth());
    }
}
