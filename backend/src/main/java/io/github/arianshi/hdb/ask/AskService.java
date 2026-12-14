package io.github.arianshi.hdb.ask;

import java.util.Optional;
import java.util.concurrent.Executor;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Starts Ask runs in the background, and serves their progress to whoever is watching. */
@Service
@Profile("!refresh-snapshot")
public class AskService {

    private final AskPipeline pipeline;
    private final AskRunStore store;
    private final Executor executor;

    public AskService(AskPipeline pipeline, AskRunStore store, Executor askExecutor) {
        this.pipeline = pipeline;
        this.store = store;
        this.executor = askExecutor;
    }

    /** Starts a run and returns its id at once; the answer arrives through the run. */
    public String submit(String question) {
        AskRun run = store.create(question);
        executor.execute(() -> execute(run));
        return run.id();
    }

    public Optional<AskRun> get(String id) {
        return store.get(id);
    }

    /** A stream of the run's events, ending with its result. Empty when there is no such run. */
    public Optional<SseEmitter> subscribe(String id) {
        return store.get(id).map(run -> {
            SseEmitter viewer = new SseEmitter(0L);
            run.subscribe(viewer);
            return viewer;
        });
    }

    /** Sends a comment to every open stream so a quiet connection is not closed by the proxy in front. */
    @Scheduled(fixedRateString = "${app.ask.heartbeat-millis:15000}")
    public void heartbeat() {
        for (AskRun run : store.all()) {
            run.heartbeat();
        }
    }

    private void execute(AskRun run) {
        AskResult outcome;
        try {
            outcome = pipeline.run(run.question(), run::record);
        } catch (RuntimeException e) {
            outcome = new AskResult(
                    RunStatus.FAILED,
                    run.question(),
                    null,
                    java.util.List.of(),
                    null,
                    null,
                    java.util.List.of(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    java.util.List.of(),
                    "The answer could not be produced: " + e.getClass().getSimpleName());
        }
        run.finish(outcome);
    }
}
