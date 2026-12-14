package io.github.arianshi.hdb.support;

import java.util.concurrent.Executor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Runs each Ask run on the calling thread, so a run is finished by the time the request returns. */
@TestConfiguration(proxyBeanMethods = false)
public class SyncAskConfig {

    @Bean
    @Primary
    Executor testAskExecutor() {
        return Runnable::run;
    }
}
