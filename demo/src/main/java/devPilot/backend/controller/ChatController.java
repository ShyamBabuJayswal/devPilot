package devPilot.backend.controller;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import devPilot.backend.dto.Dtos.AskRequest;
import devPilot.backend.dto.Dtos.ConversationView;
import devPilot.backend.dto.Dtos.MessageView;
import devPilot.backend.dto.Dtos.Source;
import devPilot.backend.entity.Conversation;
import devPilot.backend.exceptions.ApiException;
import devPilot.backend.exceptions.ChatLimitException;
import devPilot.backend.security.AppUserPrinciple;
import devPilot.backend.services.ChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ChatController {
    private static final long TIMEOUT_MS = 180_000;

    private final ChatService chat;
    private final ThreadPoolTaskExecutor chatExecutor;

    @GetMapping("/repos/{repoId}/conversations")
    List<ConversationView> conversations(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID repoId) {
        return chat.list(user.getId(), repoId).stream().map(ConversationView::of).toList();
    }

    @GetMapping("/conversations/{conversationId}/messages")
    List<MessageView> messages(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID conversationId) {
        return chat.messages(user.getId(), conversationId);
    }

    @DeleteMapping("/conversations/{conversationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID conversationId) {
        chat.delete(user.getId(), conversationId);
    }

    /** Streams these events: conversation, sources, text (many), then done or error. */
    @PostMapping(path = "/repos/{repoId}/ask")
    SseEmitter ask(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID repoId,
                   @Valid @RequestBody AskRequest request) {
        UUID userId = user.getId();
        Conversation conversation = chat.prepare(userId, repoId, request.conversationId(), request.question());
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        try {
            chatExecutor.execute(() -> answer(emitter, userId, conversation, request.question()));
        } catch (TaskRejectedException ex) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Too many questions right now. Please try again.");
        }
        return emitter;
    }

    private void answer(SseEmitter emitter, UUID userId, Conversation conversation, String question) {
        try {
            send(emitter, "conversation", ConversationView.of(conversation));
            MessageView saved = chat.answer(userId, conversation, question, new ChatService.Listener() {
                @Override
                public void onSources(List<Source> sources) {
                    send(emitter, "sources", sources);
                }

                @Override
                public boolean onText(String text) {
                    return send(emitter, "text", Map.of("text", text));
                }
            });
            send(emitter, "done", saved);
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
