package devPilot.backend.ai;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.openai.errors.OpenAIServiceException;
import devPilot.backend.entity.AiProvider;
import devPilot.backend.exceptions.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Waits when Gemini's free limit per minute is reached, and remembers when a limit is used up so that
 * OpenAI can take over. Chat and embeddings have separate limits.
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

    private final AiModels models;
    private final java.util.Map<Use, Instant> usedUpUntil = new java.util.concurrent.ConcurrentHashMap<>();

    /** The provider to start new work with. */
    public AiProvider choose(Use use) {
        boolean gemini = models.configured(AiProvider.GEMINI);
        if (gemini && !usedUp(use)) {
            return AiProvider.GEMINI;
        }
        return models.configured(AiProvider.OPENAI) || !gemini ? AiProvider.OPENAI : AiProvider.GEMINI;
    }

    public boolean usedUp(Use use) {
        Instant until = usedUpUntil.get(use);
        return until != null && Instant.now().isBefore(until);
    }

    /** Runs a Gemini request, waiting and trying again up to maxWaits times. */
    public <T> T call(Use use, int maxWaits, Duration longestWait, Supplier<T> request) {
        if (usedUp(use)) {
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
                    usedUpUntil.put(use, daily ? nextReset() : Instant.now().plus(SHORT_BREAK));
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
