package devPilot.backend.ai;

import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;

import devPilot.backend.config.AppProperties;
import devPilot.backend.entity.AiProvider;
import devPilot.backend.exceptions.ChatLimitException;
import devPilot.backend.services.BudgetService;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;

/** Lets an AI write a text, within Gemini's free limits or the monthly budget for OpenAI. */
@Component
@RequiredArgsConstructor
public class AiWriter {
    private static final Duration LONGEST_WAIT = Duration.ofSeconds(25);

    private final AiModels models;
    private final GeminiLimits limits;
    private final BudgetService budget;
    private final AppProperties properties;

    /** Hands over the text while it is being written. Returning false from onText stops it. */
    public String write(AiProvider provider, List<Message> prompt, Predicate<String> onText) {
        return provider == AiProvider.GEMINI ? writeFree(prompt, onText) : writePaid(prompt, onText);
    }

    /** The error for a chat that Gemini cannot continue. */
    public RuntimeException limitReached(GeminiLimitException cause) {
        return models.configured(AiProvider.OPENAI) ? new ChatLimitException() : new GeminiLimitException(cause);
    }

    public static long characters(List<Message> prompt) {
        return prompt.stream().mapToLong(message -> message.getText().length()).sum();
    }

    private String writeFree(List<Message> prompt, Predicate<String> onText) {
        StringBuilder answer = new StringBuilder();
        try {
            return limits.chat(1, LONGEST_WAIT, model -> {
                try (var responses = model.stream(new Prompt(prompt)).toStream()) {
                    for (var iterator = responses.iterator(); iterator.hasNext(); ) {
                        String text = text(iterator.next());
                        answer.append(text);
                        if (!text.isEmpty() && !onText.test(text)) {
                            break;
                        }
                    }
                } catch (RuntimeException ex) {
                    // Text that was already shown must not be sent twice by another try.
                    throw answer.isEmpty() ? ex : AiErrors.toApiException(ex, AiProvider.GEMINI);
                }
                return answer.toString();
            });
        } catch (GeminiLimitException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw AiErrors.toApiException(ex, AiProvider.GEMINI);
        }
    }

    private String writePaid(List<Message> prompt, Predicate<String> onText) {
        long estimatedInput = BudgetService.estimateTokens(characters(prompt));
        BudgetService.Reservation reservation =
                budget.reserve(budget.chatCost(estimatedInput, properties.chat().maxOutputTokens()));

        StringBuilder answer = new StringBuilder();
        Usage usage = null;
        boolean stopped = false;
        RuntimeException failure = null;
        // Closing the stream cancels the request to OpenAI.
        try (var responses = models.chat(AiProvider.OPENAI).stream(new Prompt(prompt)).toStream()) {
            for (var iterator = responses.iterator(); iterator.hasNext(); ) {
                ChatResponse response = iterator.next();
                Usage reported = response.getMetadata().getUsage();
                if (reported != null && reported.getTotalTokens() != null && reported.getTotalTokens() > 0) {
                    usage = reported;
                }
                String text = text(response);
                if (!text.isEmpty()) {
                    answer.append(text);
                    if (!onText.test(text)) {
                        stopped = true;
                        break;
                    }
                }
            }
        } catch (RuntimeException ex) {
            failure = ex;
        }

        if (usage != null) {
            budget.settle(reservation, budget.chatCost(usage.getPromptTokens(), usage.getCompletionTokens()));
        } else if (failure != null && answer.isEmpty()) {
            budget.settle(reservation, 0); // OpenAI rejected the request, so nothing was charged.
        } else if (stopped || failure != null) {
            budget.settle(reservation, budget.chatCost(estimatedInput, BudgetService.estimateTokens(answer.length())));
        }
        if (failure != null) {
            throw AiErrors.toApiException(failure, AiProvider.OPENAI);
        }
        return answer.toString();
    }

    private static String text(ChatResponse response) {
        String text = response.getResult() == null ? null : response.getResult().getOutput().getText();
        return text == null ? "" : text;
    }
}
