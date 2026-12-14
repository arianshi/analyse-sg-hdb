package io.github.arianshi.hdb.web;

import io.github.arianshi.hdb.ask.AskRun;
import io.github.arianshi.hdb.ask.AskService;
import io.github.arianshi.hdb.ask.RunStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** The Ask panel's API: start a question, watch its stages, and read its answer. */
@RestController
@RequestMapping("/api/ask")
@Profile("!refresh-snapshot")
public class AskController {

    private static final List<String> SAMPLES = List.of(
            "Which towns rose most since 2020?",
            "Compare Bishan and Ang Mo Kio prices in 2024",
            "How does remaining lease affect price per sqm?",
            "Punggol prices over time",
            "What is the record sale price?");

    /** A question as sent: 3 to 300 characters. */
    public record AskRequest(@NotBlank @Size(min = 3, max = 300) String question) {}

    private final AskService ask;

    public AskController(AskService ask) {
        this.ask = ask;
    }

    @PostMapping
    public ResponseEntity<Map<String, String>> start(@Valid @RequestBody AskRequest request) {
        String id = ask.submit(request.question().trim());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("id", id));
    }

    @GetMapping(value = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@PathVariable String id) {
        return ask.subscribe(id).orElseThrow(() -> new NotFoundException("no Ask run has the id " + id));
    }

    @GetMapping("/{id}")
    public Map<String, Object> run(@PathVariable String id) {
        AskRun run = ask.get(id).orElseThrow(() -> new NotFoundException("no Ask run has the id " + id));
        RunStatus status = run.status();
        return Map.of(
                "id", run.id(),
                "question", run.question(),
                "status", status,
                "result", run.result() == null ? "" : run.result(),
                "events", run.events());
    }

    @GetMapping("/samples")
    public List<String> samples() {
        return SAMPLES;
    }
}
