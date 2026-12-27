package devPilot.backend.rag;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;

import devPilot.backend.ai.AiErrors;
import devPilot.backend.ai.AiModels;
import devPilot.backend.ai.GeminiLimits;
import devPilot.backend.entity.AiProvider;
import devPilot.backend.services.BudgetService;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.stereotype.Service;

/**
 * Creates embeddings. OpenAI's cost counts against the monthly limit.
 * Vectors from different providers cannot be compared, so a repo and its questions must use the same one.
 */
@Service
@RequiredArgsConstructor
public class EmbeddingService {
    private static final Duration LONGEST_WAIT = Duration.ofSeconds(65);
    private static final int INDEXING_WAITS = 8;

    private final AiModels models;
    private final GeminiLimits limits;
    private final BudgetService budget;

    /** For indexing: waits as long as needed for Gemini's limit per minute. */
    public List<float[]> embedCode(AiProvider provider, List<String> texts) {
        return embed(provider, texts, INDEXING_WAITS);
    }

    /** For a question: does not keep the user waiting. */
    public float[] embedQuestion(AiProvider provider, String text) {
        return embed(provider, List.of(text), 0).getFirst();
    }

    private List<float[]> embed(AiProvider provider, List<String> texts, int waits) {
        EmbeddingResponse response;
        if (provider == AiProvider.GEMINI) {
            try {
                response = limits.call(GeminiLimits.Use.EMBEDDING, waits, LONGEST_WAIT,
                        () -> models.embedding(provider).embedForResponse(texts));
            } catch (RuntimeException ex) {
                throw AiErrors.toApiException(ex, provider);
            }
        } else {
            response = paid(provider, texts);
        }
        return response.getResults().stream()
                .sorted(Comparator.comparing(Embedding::getIndex))
                .map(Embedding::getOutput)
                .toList();
    }

    private EmbeddingResponse paid(AiProvider provider, List<String> texts) {
        long characters = texts.stream().mapToLong(String::length).sum();
        BudgetService.Reservation reservation =
                budget.reserve(budget.embeddingCost(BudgetService.estimateTokens(characters)));
        EmbeddingResponse response;
        try {
            response = models.embedding(provider).embedForResponse(texts);
        } catch (RuntimeException ex) {
            budget.settle(reservation, 0);
            throw AiErrors.toApiException(ex, provider);
        }
        Integer tokens = response.getMetadata().getUsage() == null
                ? null : response.getMetadata().getUsage().getTotalTokens();
        if (tokens != null && tokens > 0) {
            budget.settle(reservation, budget.embeddingCost(tokens));
        }
        return response;
    }
}
