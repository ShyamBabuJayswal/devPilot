package devPilot.backend.exceptions;

import org.springframework.http.HttpStatus;

/** This chat cannot continue, but a new one can, because new chats use the other AI provider. */
public class ChatLimitException extends ApiException {
    public ChatLimitException() {
        super(HttpStatus.TOO_MANY_REQUESTS, "This chat has reached its limit. Start a new chat to continue.");
    }
}
