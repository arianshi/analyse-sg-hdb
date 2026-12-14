package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.AppProperties;
import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.data.DatasetState;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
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
    IntentParser intentParser(DataService data) {
        return new RuleBasedIntentParser(() -> {
            DatasetState state = data.current();
            return Vocabulary.from(state.meta(), state.lastCompleteMonth());
        });
    }
}
