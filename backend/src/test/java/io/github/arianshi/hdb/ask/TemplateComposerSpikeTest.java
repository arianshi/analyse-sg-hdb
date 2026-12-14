package io.github.arianshi.hdb.ask;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.insights.Fact;
import io.github.arianshi.hdb.insights.InsightService;
import io.github.arianshi.hdb.support.AbstractAppTest;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "test.data=spike")
class TemplateComposerSpikeTest extends AbstractAppTest {

    @Autowired
    InsightService insights;

    @Autowired
    DataService data;

    @Test
    void templateDraftsVerifyOnSpikedData() {
        List<Fact> facts = insights.insights(Filters.none());

        Verification v = new Verifier(new HashSet<>(data.current().meta().towns()))
                .verify(TemplateComposer.compose(facts), facts);

        assertThat(v.feedback(10)).isEmpty();
        assertThat(v.passed()).isTrue();
    }
}
