package io.github.arianshi.hdb.ask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AskRunStoreTest {

    @Test
    void evictsOldestBeyondMax() {
        AskRunStore store = new AskRunStore(2);
        AskRun first = store.create("one");
        AskRun second = store.create("two");
        AskRun third = store.create("three");

        assertThat(store.get(first.id())).isEmpty();
        assertThat(store.get(second.id())).isPresent();
        assertThat(store.get(third.id())).isPresent();
        assertThat(store.all()).hasSize(2);
    }

    @Test
    void rejectsAZeroCapacity() {
        assertThatThrownBy(() -> new AskRunStore(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
