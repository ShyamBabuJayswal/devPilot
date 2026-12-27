package devPilot.backend.ai;

import devPilot.backend.exceptions.ApiException;
import org.springframework.http.HttpStatus;

/** Gemini's free limit is used up for now. */
public class GeminiLimitException extends ApiException {
    public GeminiLimitException(Throwable cause) {
        super(HttpStatus.TOO_MANY_REQUESTS,
                "The free Gemini limit is used up for now. Please try again later.", cause);
    }
}
