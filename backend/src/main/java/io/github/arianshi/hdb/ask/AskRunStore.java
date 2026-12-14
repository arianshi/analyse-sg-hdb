package io.github.arianshi.hdb.ask;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Keeps the most recent Ask runs in memory, and forgets the oldest beyond {@code maxRuns}. */
public final class AskRunStore {

    private final int maxRuns;
    private final Map<String, AskRun> runs = new LinkedHashMap<>();

    public AskRunStore(int maxRuns) {
        if (maxRuns < 1) {
            throw new IllegalArgumentException("maxRuns must be at least 1");
        }
        this.maxRuns = maxRuns;
    }

    public synchronized AskRun create(String question) {
        AskRun run = new AskRun(UUID.randomUUID().toString(), question);
        runs.put(run.id(), run);
        while (runs.size() > maxRuns) {
            String oldest = runs.keySet().iterator().next();
            runs.remove(oldest);
        }
        return run;
    }

    public synchronized Optional<AskRun> get(String id) {
        return Optional.ofNullable(runs.get(id));
    }

    public synchronized List<AskRun> all() {
        return new ArrayList<>(runs.values());
    }
}
