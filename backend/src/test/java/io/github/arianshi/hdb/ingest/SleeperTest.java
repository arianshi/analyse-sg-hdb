package io.github.arianshi.hdb.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.arianshi.hdb.ingest.DataSourceException.Code;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class SleeperTest {

    @Test
    void theSystemSleeperReallyWaits() {
        long start = System.nanoTime();

        Sleeper.system().sleep(Duration.ofMillis(40));

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(35));
    }

    @Test
    void aninterruptedWaitIsReportedAndKeepsTheInterruptFlag() {
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> Sleeper.system().sleep(Duration.ofSeconds(10)))
                    .isInstanceOfSatisfying(
                            DataSourceException.class, e -> assertThat(e.code()).isEqualTo(Code.UNAVAILABLE));
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }
}
