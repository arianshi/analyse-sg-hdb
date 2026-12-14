package io.github.arianshi.hdb.ask;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.data.DatasetState;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.insights.Fact;
import io.github.arianshi.hdb.insights.InsightService;
import io.github.arianshi.hdb.support.AbstractAppTest;
import java.util.HashSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Whatever the facts say, the template's sentences must pass the verifier: the offline answer is correct by build. */
class TemplateComposerTest extends AbstractAppTest {

    @Autowired
    InsightService insights;

    @Autowired
    DataService data;

    @Test
    void templateDraftsAlwaysVerify() {
        DatasetState state = data.current();
        var towns = new HashSet<>(state.meta().towns());
        java.util.List<Fact> facts = insights.insights(Filters.none());

        Verification v = new Verifier(towns).verify(TemplateComposer.compose(facts), facts);

        assertThat(facts).isNotEmpty();
        assertThat(v.feedback(10)).isEmpty();
        assertThat(v.passed()).isTrue();
    }
}
