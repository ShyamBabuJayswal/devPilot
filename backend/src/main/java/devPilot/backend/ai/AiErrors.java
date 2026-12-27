package devPilot.backend.ai;

import com.openai.errors.OpenAIServiceException;
import devPilot.backend.entity.AiProvider;
import devPilot.backend.exceptions.ApiException;
import org.springframework.http.HttpStatus;

public final class AiErrors {
    private AiErrors() {
    }

    /** Turns a failed AI request into a message the user can act on. */
    public static ApiException toApiException(Throwable error, AiProvider provider) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ApiException known) {
                return known;
            }
        }
        String name = provider.label;
        OpenAIServiceException failure = GeminiLimits.serviceError(error);
        if (failure == null) {
            return new ApiException(HttpStatus.BAD_GATEWAY, "Could not reach " + name + ". Please try again.", error);
        }
        int status = failure.statusCode();
        // Gemini answers 400 when the key is wrong.
        if (status == 401 || status == 403 || status == 400 && GeminiLimits.text(failure).contains("API key")) {
            return new ApiException(HttpStatus.BAD_GATEWAY, "The %s API key is missing or not valid. Check %s in backend/.env."
                    .formatted(name, provider.keyName), error);
        }
        if (status == 429) {
            return new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    name + " is refusing requests: its rate limit, spend limit or credit has run out.", error);
        }
        return new ApiException(HttpStatus.BAD_GATEWAY, name + " returned an error. Please try again.", error);
    }
}
