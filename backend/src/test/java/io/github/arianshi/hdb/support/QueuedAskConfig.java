package io.github.arianshi.hdb.support;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.Executor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Holds each Ask run until the test starts it, so a test can watch a run while it is still in progress. */
@TestConfiguration(proxyBeanMethods = false)
public class QueuedAskConfig {

    public static final Deque<Runnable> PENDING = new ArrayDeque<>();

    @Bean
    @Primary
    Executor testAskExecutor() {
        return PENDING::add;
    }
}
