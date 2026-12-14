package io.github.arianshi.hdb.ask;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * One Ask run: its question, its events so far, and the viewers streaming them. A viewer who connects late first gets
 * every event already sent, then the rest as they happen.
 */
public final class AskRun {

    private final String id;
    private final String question;
    private final List<AskEvent> events = new ArrayList<>();
    private final List<SseEmitter> viewers = new ArrayList<>();
    private RunStatus status = RunStatus.RUNNING;
    private AskResult result;

    AskRun(String id, String question) {
        this.id = id;
        this.question = question;
    }

    public String id() {
        return id;
    }

    public String question() {
        return question;
    }

    public synchronized RunStatus status() {
        return status;
    }

    public synchronized AskResult result() {
        return result;
    }

    public synchronized List<AskEvent> events() {
        return List.copyOf(events);
    }

    synchronized void record(AskEvent event) {
        events.add(event);
        send(event.stage(), event);
    }

    synchronized void finish(AskResult outcome) {
        status = outcome.status();
        result = outcome;
        for (SseEmitter viewer : viewers) {
            try {
                viewer.send(SseEmitter.event().name("result").data(outcome));
                viewer.complete();
            } catch (IOException | IllegalStateException e) {
                // the viewer has gone; there is no one to tell
            }
        }
        viewers.clear();
    }

    /** Sends the events so far, then streams the rest; a finished run sends its result and closes. */
    synchronized void subscribe(SseEmitter viewer) {
        try {
            for (AskEvent e : events) {
                viewer.send(SseEmitter.event().name("stage").data(e));
            }
            if (result != null) {
                viewer.send(SseEmitter.event().name("result").data(result));
                viewer.complete();
                return;
            }
        } catch (IOException | IllegalStateException e) {
            return;
        }
        viewers.add(viewer);
        viewer.onCompletion(() -> remove(viewer));
        viewer.onTimeout(() -> remove(viewer));
    }

    /** Keeps an idle connection open through a proxy that closes quiet ones. */
    synchronized void heartbeat() {
        viewers.removeIf(v -> {
            try {
                v.send(SseEmitter.event().comment("heartbeat"));
                return false;
            } catch (IOException | IllegalStateException e) {
                return true;
            }
        });
    }

    private synchronized void remove(SseEmitter viewer) {
        viewers.remove(viewer);
    }

    private void send(String name, Object data) {
        viewers.removeIf(v -> {
            try {
                v.send(SseEmitter.event().name(name).data(data));
                return false;
            } catch (IOException | IllegalStateException e) {
                return true;
            }
        });
    }
}
