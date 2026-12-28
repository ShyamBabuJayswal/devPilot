package devPilot.backend.ai;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.openai.errors.OpenAIServiceException;
import devPilot.backend.entity.AiProvider;
import devPilot.backend.exceptions.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Component;

/**
 * Waits when Gemini's free limit per minute is reached, and remembers when a limit is used up so that
 * another model can take over. Each Gemini model has a limit of its own.
 */
@Component
@RequiredArgsConstructor
public class GeminiLimits {
    /** Gemini's daily limits start again at midnight in this time zone. */
    private static final ZoneId RESET_ZONE = ZoneId.of("America/Los_Angeles");
    private static final Duration SHORT_BREAK = Duration.ofMinutes(5);
    private static final Duration DEFAULT_WAIT = Duration.ofSeconds(15);
    private static final Pattern WAIT =
            Pattern.compile("(?:retry in |retryDelay\\W{1,6})(\\d+)", Pattern.CASE_INSENSITIVE);

    public enum Use { CHAT, EMBEDDING }

    private enum Model { CHAT, BACKUP_CHAT, EMBEDDING }

    private final AiModels models;
    private final java.util.Map<Model, Instant> usedUpUntil = new java.util.concurrent.ConcurrentHashMap<>();

    /** The provider to start new work with. */
    public AiProvider choose(Use use) {
        boolean gemini = models.configured(AiProvider.GEMINI);
        if (gemini && !usedUp(use)) {
            return AiProvider.GEMINI;
        }
        return models.configured(AiProvider.OPENAI) || !gemini ? AiProvider.OPENAI : AiProvider.GEMINI;
    }

    /** For chats, true only when the backup model is used up too. */
    public boolean usedUp(Use use) {
        return use == Use.EMBEDDING ? usedUp(Model.EMBEDDING) : usedUp(Model.CHAT) && usedUp(Model.BACKUP_CHAT);
    }

    private boolean usedUp(Model model) {
        Instant until = usedUpUntil.get(model);
        return until != null && Instant.now().isBefore(until);
    }

    public <T> T embed(int maxWaits, Duration longestWait, Supplier<T> request) {
        return call(Model.EMBEDDING, maxWaits, longestWait, request);
    }

    /** Asks the first chat model. When it is at its limit or overloaded, the backup answers without a wait. */
    public <T> T chat(int maxWaits, Duration longestWait, Function<ChatModel, T> request) {
        try {
            return call(Model.CHAT, 0, longestWait, () -> request.apply(models.chat(AiProvider.GEMINI)));
        } catch (RuntimeException ex) {
            OpenAIServiceException error = serviceError(ex);
            boolean overloaded = !(ex instanceof ApiException) && error != null && error.statusCode() == 503;
            if (!(ex instanceof GeminiLimitException) && !overloaded) {
                throw ex;
            }
        }
        return call(Model.BACKUP_CHAT, maxWaits, longestWait, () -> request.apply(models.geminiBackupChat()));
    }

    /** Runs a Gemini request, waiting and trying again up to maxWaits times. */
    private <T> T call(Model model, int maxWaits, Duration longestWait, Supplier<T> request) {
        if (usedUp(model)) {
            throw new GeminiLimitException(null);
        }
        for (int waits = 0; ; waits++) {
            try {
                return request.get();
            } catch (ApiException ex) {
                throw ex; // Already handled, for example when an answer broke off halfway.
            } catch (RuntimeException ex) {
                OpenAIServiceException error = serviceError(ex);
                boolean limited = error != null && error.statusCode() == 429;
                boolean overloaded = error != null && error.statusCode() == 503;
                if (!limited && !overloaded) {
                    throw ex;
                }
                boolean daily = limited && text(error).contains("PerDay");
                if (!daily && waits < maxWaits) {
                    sleep(waitTime(text(error), longestWait));
                } else if (limited) {
                    usedUpUntil.put(model, daily ? nextReset() : Instant.now().plus(SHORT_BREAK));
                    throw new GeminiLimitException(ex);
                } else {
                    throw ex;
                }
            }
        }
    }

    /** Forgets the limits. For tests. */
    public void reset() {
        usedUpUntil.clear();
    }

    static Duration waitTime(String text, Duration longest) {
        Matcher matcher = WAIT.matcher(text);
        Duration wait = matcher.find() ? Duration.ofSeconds(Long.parseLong(matcher.group(1)) + 1) : DEFAULT_WAIT;
        return wait.compareTo(longest) > 0 ? longest : wait;
    }

    static OpenAIServiceException serviceError(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof OpenAIServiceException found) {
                return found;
            }
        }
        return null;
    }

    static String text(OpenAIServiceException error) {
        return error.getMessage() + " " + error.body();
    }

    private static Instant nextReset() {
        return ZonedDateTime.now(RESET_ZONE).toLocalDate().plusDays(1).atStartOfDay(RESET_ZONE).toInstant();
    }

    private static void sleep(Duration time) {
        try {
            Thread.sleep(time);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }
}
