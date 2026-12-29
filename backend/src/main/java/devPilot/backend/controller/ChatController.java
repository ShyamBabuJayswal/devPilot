package devPilot.backend.controller;

import java.util.List;
import java.util.UUID;

import devPilot.backend.dto.Dtos.AskRequest;
import devPilot.backend.dto.Dtos.ConversationView;
import devPilot.backend.dto.Dtos.MessageView;
import devPilot.backend.dto.Dtos.ShareLink;
import devPilot.backend.security.AppUserPrinciple;
import devPilot.backend.services.ChatService;
import devPilot.backend.services.ShareService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ChatController {
    private final ChatService chat;
    private final ShareService shares;
    private final AnswerStream stream;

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

    @PostMapping("/conversations/{conversationId}/share")
    ShareLink share(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID conversationId) {
        return new ShareLink(shares.share(user.getId(), conversationId));
    }

    @DeleteMapping("/conversations/{conversationId}/share")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void stopSharing(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID conversationId) {
        shares.stop(user.getId(), conversationId);
    }

    @PostMapping("/repos/{repoId}/ask")
    SseEmitter ask(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID repoId,
                   @Valid @RequestBody AskRequest request) {
        UUID userId = user.getId();
        ChatService.Question question = chat.prepare(userId, repoId, request.conversationId(), request.question(),
                Boolean.TRUE.equals(request.deep()));
        return stream.start(ConversationView.of(question.conversation()),
                listener -> chat.answer(userId, question, listener));
    }
}
