package io.github.arianshi.hdb.ask;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.insights.InsightService;
import io.github.arianshi.hdb.support.AbstractAppTest;
import io.github.arianshi.hdb.support.FakeLlmConfig;
import java.util.HashSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

@Import(FakeLlmConfig.class)
class AskPipelineLlmTest extends AbstractAppTest {

    private static final String QUESTION = "How have Ang Mo Kio prices moved over time?";

    @Autowired
    AskPipeline pipeline;

    @Autowired
    DataService data;

    @AfterEach
    void reset() {
        FakeLlmConfig.FAKE.reset();
    }

    @Test
    void goodLlmDraftPublished() {
        AskResult r = pipeline.run(QUESTION, e -> {});

        assertThat(r.status()).isEqualTo(RunStatus.COMPLETED);
        assertThat(r.report().source()).isEqualTo("llm:fake");
        assertThat(r.provider()).isEqualTo("fake");
        assertThat(r.inputTokens()).isEqualTo(10 + 100);
        assertThat(r.outputTokens()).isEqualTo(5 + 50);
    }

    @Test
    void wrongDirectionTwiceFallsBackToTemplate() {
        FakeLlmConfig.FAKE.answerWith(req -> req.task().equals("intent")
                ? FakeLlmClient.intent(FakeLlmClient.INTENT_AMK)
                : FakeLlmClient.draftOf(req.prompt(), s -> s.replace("rose", "fell")));

        AskResult r = pipeline.run(QUESTION, e -> {});

        assertThat(r.report().source()).isEqualTo("template-fallback");
        assertThat(r.verification().passed()).isTrue();
        assertThat(r.warnings()).anyMatch(w -> w.contains("failed verification twice"));
    }

    @Test
    void neverPublishesUnverifiedDraft() {
        FakeLlmConfig.FAKE.answerWith(req -> req.task().equals("intent")
                ? FakeLlmClient.intent(FakeLlmClient.INTENT_AMK)
                : FakeLlmClient.draftOf(req.prompt(), s -> s + " It reached S$1,234,567."));

        AskResult r = pipeline.run(QUESTION, e -> {});

        assertThat(r.report()).isNotNull();
        var towns = new HashSet<>(data.current().meta().towns());
        assertThat(new Verifier(towns).verify(r.report(), r.facts()).passed()).isTrue();
    }
}
