package io.github.arianshi.hdb.ask;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.TextBlock;
import io.github.arianshi.hdb.AppProperties;
import java.util.stream.Collectors;

/** Claude, through the official Anthropic SDK. Only created when an API key is configured. */
public final class AnthropicLlmClient implements LlmClient {

    private final AnthropicClient client;
    private final String model;

    public AnthropicLlmClient(AppProperties props) {
        this.client = AnthropicOkHttpClient.builder().apiKey(props.ask().anthropicApiKey()).build();
        this.model = props.ask().anthropicModel();
    }

    @Override
    public LlmReply complete(LlmRequest request) {
        MessageCreateParams params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(request.maxTokens())
                .system(request.system())
                .addUserMessage(request.prompt())
                .build();
        Message response = client.messages().create(params);
        String text = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(TextBlock::text)
                .collect(Collectors.joining());
        return new LlmReply(
                text,
                Math.toIntExact(response.usage().inputTokens()),
                Math.toIntExact(response.usage().outputTokens()));
    }

    @Override
    public String provider() {
        return "anthropic";
    }

    @Override
    public String model() {
        return model;
    }
}
