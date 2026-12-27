package devPilot.backend.ai;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import devPilot.backend.config.AppProperties;
import devPilot.backend.entity.AiProvider;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.setup.OpenAiSetup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** The chat and embedding model of each provider. Gemini is called through its OpenAI-compatible API. */
@Component
public class AiModels {
    private final ChatModel openAiChat;
    private final EmbeddingModel openAiEmbedding;
    private final boolean openAiConfigured;
    private final ChatModel geminiChat;
    private final EmbeddingModel geminiEmbedding;
    private final boolean geminiConfigured;

    public AiModels(ChatModel openAiChat, EmbeddingModel openAiEmbedding, AppProperties properties,
                    @Value("${spring.ai.openai.api-key}") String openAiKey) {
        this.openAiChat = openAiChat;
        this.openAiEmbedding = openAiEmbedding;
        this.openAiConfigured = isKey(openAiKey);

        AppProperties.Gemini gemini = properties.gemini();
        this.geminiConfigured = isKey(gemini.apiKey());
        // No automatic retries: GeminiLimits decides how long to wait.
        this.geminiChat = OpenAiChatModel.builder().options((OpenAiChatOptions) OpenAiChatOptions.builder()
                .baseUrl(gemini.baseUrl())
                .apiKey(gemini.apiKey())
                .maxRetries(0)
                .model(gemini.chatModel())
                .maxTokens(gemini.maxOutputTokens())
                .reasoningEffort("low")
                // No stream options: Spring AI adds include_obfuscation to them, which Gemini rejects.
                .build()).build();
        this.geminiEmbedding = new GeminiEmbeddingModel(OpenAiSetup.setupSyncClient(
                gemini.baseUrl(), gemini.apiKey(), null, null, null, null, false, false, gemini.embeddingModel(),
                Duration.ofSeconds(60), 0, null, Map.of(), ObservationRegistry.NOOP, null, List.of()),
                gemini.embeddingModel());
    }

    public boolean configured(AiProvider provider) {
        return provider == AiProvider.GEMINI ? geminiConfigured : openAiConfigured;
    }

    public ChatModel chat(AiProvider provider) {
        return provider == AiProvider.GEMINI ? geminiChat : openAiChat;
    }

    public EmbeddingModel embedding(AiProvider provider) {
        return provider == AiProvider.GEMINI ? geminiEmbedding : openAiEmbedding;
    }

    private static boolean isKey(String value) {
        return value != null && !value.isBlank() && !value.startsWith("not-configured");
    }
}
