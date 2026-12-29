package devPilot.backend.controller;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import devPilot.backend.dto.Dtos.AskRequest;
import devPilot.backend.dto.Dtos.ChatLimits;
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

@Tag(name = "Chats", description = "Questions about a repo, and sharing the answers")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ChatController {
    private final ChatService chat;
    private final ShareService shares;
    private final AnswerStream stream;

    @Operation(summary = "List the chats about a repo")
    @GetMapping("/repos/{repoId}/conversations")
    List<ConversationView> conversations(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID repoId) {
        return chat.list(user.getId(), repoId).stream().map(ConversationView::of).toList();
    }

    @Operation(summary = "Get the messages of a chat")
    @GetMapping("/conversations/{conversationId}/messages")
    List<MessageView> messages(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID conversationId) {
        return chat.messages(user.getId(), conversationId);
    }

    @Operation(summary = "Delete a chat")
    @DeleteMapping("/conversations/{conversationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID conversationId) {
        chat.delete(user.getId(), conversationId);
    }

    @Operation(summary = "Get how many chats you have, and how long they stay")
    @GetMapping("/conversations/limits")
    ChatLimits limits(@AuthenticationPrincipal AppUserPrinciple user) {
        return chat.limits(user.getId());
    }

    @Operation(summary = "Keep a chat, so that it is not deleted by itself")
    @PostMapping("/conversations/{conversationId}/keep")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void keep(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID conversationId) {
        chat.keep(user.getId(), conversationId);
    }

    @Operation(summary = "Stop keeping a chat. Its time starts again")
    @DeleteMapping("/conversations/{conversationId}/keep")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void stopKeeping(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID conversationId) {
        chat.stopKeeping(user.getId(), conversationId);
    }

    @Operation(summary = "Create the link to a chat, or add the newest messages to it")
    @PostMapping("/conversations/{conversationId}/share")
    ShareLink share(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID conversationId) {
        return new ShareLink(shares.share(user.getId(), conversationId));
    }

    @Operation(summary = "Stop sharing a chat")
    @DeleteMapping("/conversations/{conversationId}/share")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void stopSharing(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID conversationId) {
        shares.stop(user.getId(), conversationId);
    }

    @Operation(summary = "Ask a question. The answer arrives as a stream of events")
    @ApiResponse(responseCode = "200", content = @Content(mediaType = "text/event-stream",
            schema = @Schema(type = "string")))
    @PostMapping("/repos/{repoId}/ask")
    SseEmitter ask(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID repoId,
                   @Valid @RequestBody AskRequest request) {
        UUID userId = user.getId();
        ChatService.Question question = chat.prepare(userId, repoId, request.conversationId(), request.question(),
                Boolean.TRUE.equals(request.deep()), Boolean.TRUE.equals(request.again()));
        return stream.start(ConversationView.of(question.conversation()),
                listener -> chat.answer(userId, question, listener));
    }
}
