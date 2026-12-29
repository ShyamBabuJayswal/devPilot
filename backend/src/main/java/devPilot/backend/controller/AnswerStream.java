package devPilot.backend.controller;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import devPilot.backend.dto.Dtos.MessageView;
import devPilot.backend.dto.Dtos.Source;
import devPilot.backend.exceptions.ApiException;
import devPilot.backend.exceptions.ChatLimitException;
import devPilot.backend.services.AnswerListener;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Streams an answer as these events: conversation (not in the demo), step, sources, text (many), then done or error. */
@Slf4j
@Component
@RequiredArgsConstructor
class AnswerStream {
    private static final long TIMEOUT_MS = 180_000;

    private final ThreadPoolTaskExecutor chatExecutor;

    /** The conversation is sent first, unless it is null. */
    SseEmitter start(Object conversation, Function<AnswerListener, MessageView> answer) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        try {
            chatExecutor.execute(() -> run(emitter, conversation, answer));
        } catch (TaskRejectedException ex) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many questions right now. Please try again.");
        }
        return emitter;
    }

    private void run(SseEmitter emitter, Object conversation, Function<AnswerListener, MessageView> answer) {
        try {
            if (conversation != null) {
                send(emitter, "conversation", conversation);
            }
            send(emitter, "done", answer.apply(new AnswerListener() {
                @Override
                public void onStep(String text) {
                    send(emitter, "step", Map.of("text", text));
                }

                @Override
                public void onSources(List<Source> sources) {
                    send(emitter, "sources", sources);
                }

                @Override
                public boolean onText(String text) {
                    return send(emitter, "text", Map.of("text", text));
                }
            }));
        } catch (ApiException ex) {
            log.warn("Could not answer: {}", ex.getMessage());
            send(emitter, "error", Map.of("message", ex.getMessage(),
                    "startNewChat", ex instanceof ChatLimitException));
        } catch (Exception ex) {
            log.error("Could not answer", ex);
            send(emitter, "error", Map.of("message", "Something went wrong. Please try again."));
        } finally {
            emitter.complete();
        }
    }

    /** Returns false when the user has closed the page or pressed Stop. */
    private static boolean send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
            return true;
        } catch (IOException | IllegalStateException ex) {
            return false;
        }
    }
}
