package io.github.arianshi.hdb.ask;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.insights.Fact;
import io.github.arianshi.hdb.insights.FactKind;
import io.github.arianshi.hdb.support.AbstractAppTest;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AskPipelineTest extends AbstractAppTest {

    @Autowired
    AskPipeline pipeline;

    @Test
    void comparesTwoTowns() {
        AskResult r = pipeline.run("Compare Bishan and Ang Mo Kio prices in 2024", e -> {});

        assertThat(r.status()).isEqualTo(RunStatus.COMPLETED);
        Fact compare = r.facts().stream().filter(f -> f.kind() == FactKind.COMPARE).findFirst().orElseThrow();
        assertThat(compare.values().get("town:BISHAN").value()).isEqualTo(729_500.0);
        assertThat(compare.values().get("town:ANG MO KIO").value()).isEqualTo(529_500.0);
        assertThat(r.verification().passed()).isTrue();
        assertThat(r.provider()).isEqualTo("offline");
    }

    @Test
    void stagesInOrder() {
        List<String> stages = new ArrayList<>();

        pipeline.run("Compare Bishan and Ang Mo Kio prices in 2024", e -> stages.add(e.stage()));

        assertThat(stages).containsExactly("understand", "plan", "compute", "draft", "verify", "publish");
    }

    @Test
    void unknownPlaceCannotAnswer() {
        AskResult r = pipeline.run("Prices in Sentosa", e -> {});

        assertThat(r.status()).isEqualTo(RunStatus.CANNOT_ANSWER);
        assertThat(r.facts()).isEmpty();
        assertThat(r.report()).isNull();
        assertThat(r.reason()).contains("Sentosa");
    }

    @Test
    void zeroSaleSelectionCannotAnswer() {
        AskResult r = pipeline.run("Bishan 4-room prices", e -> {});

        assertThat(r.status()).isEqualTo(RunStatus.CANNOT_ANSWER);
        assertThat(r.reason()).isEqualTo("No sales match that selection");
    }
}
