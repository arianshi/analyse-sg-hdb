package io.github.arianshi.hdb.ask;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.arianshi.hdb.ask.IntentParser.Parsed;
import org.junit.jupiter.api.Test;

class LlmIntentParserTest {

    private final FakeLlmClient fake = new FakeLlmClient();
    private final RuleBasedIntentParser rules = new RuleBasedIntentParser(() -> RuleBasedIntentParserTest.VOCAB);
    private final LlmIntentParser parser = new LlmIntentParser(fake, rules, () -> RuleBasedIntentParserTest.VOCAB);

    @Test
    void llmIntentUsedWhenValid() {
        fake.answerWith(r -> FakeLlmClient.intent(
                "{\"answerable\":true,\"towns\":[\"BISHAN\"],\"analyses\":[\"TREND\"],\"measure\":\"PRICE\"}"));

        Parsed p = parser.parseDetailed("How have Bishan prices moved?");

        assertThat(p.intent().towns()).containsExactly("BISHAN");
        assertThat(p.provider()).isEqualTo("fake");
        assertThat(p.inputTokens()).isEqualTo(10);
        assertThat(p.warnings()).isEmpty();
    }

    @Test
    void llmIntentWithUnknownTownFallsBack() {
        fake.answerWith(r -> FakeLlmClient.intent(
                "{\"answerable\":true,\"towns\":[\"ATLANTIS\"],\"analyses\":[\"TREND\"],\"measure\":\"PRICE\"}"));

        Parsed p = parser.parseDetailed("Atlantis prices in 2024");

        assertThat(p.provider()).isEqualTo("offline");
        assertThat(p.warnings()).isNotEmpty();
    }

    @Test
    void unreadableReplyFallsBack() {
        fake.answerWith(r -> FakeLlmClient.intent("not json at all"));

        Parsed p = parser.parseDetailed("Punggol prices");

        assertThat(p.provider()).isEqualTo("offline");
        assertThat(p.warnings()).isNotEmpty();
        assertThat(p.intent().towns()).containsExactly("PUNGGOL");
    }
}
