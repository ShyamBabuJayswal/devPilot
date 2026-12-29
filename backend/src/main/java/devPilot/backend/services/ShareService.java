package devPilot.backend.services;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import devPilot.backend.dto.Dtos.MessageView;
import devPilot.backend.dto.Dtos.SharedChat;
import devPilot.backend.entity.ChatMessage;
import devPilot.backend.entity.CodeRepo;
import devPilot.backend.entity.Conversation;
import devPilot.backend.entity.User;
import devPilot.backend.exceptions.BadRequestException;
import devPilot.backend.exceptions.NotFoundException;
import devPilot.backend.repository.CodeRepoRepository;
import devPilot.backend.repository.ConversationRepository;
import devPilot.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Links that show one chat to anyone who has them. */
@Service
@RequiredArgsConstructor
public class ShareService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ChatService chats;
    private final ChatHistory history;
    private final ConversationRepository conversations;
    private final CodeRepoRepository repos;
    private final UserRepository users;

    /** Shares what is in the chat now. Sharing again keeps the link and adds the newer messages. */
    public String share(UUID userId, UUID conversationId) {
        Conversation conversation = chats.get(userId, conversationId);
        if (history.list(conversation).stream().noneMatch(m -> m.role() == ChatMessage.Role.ASSISTANT)) {
            throw new BadRequestException("This chat has no answer to share yet");
        }
        String token = conversation.getShareToken();
        if (token == null) {
            byte[] bytes = new byte[18];
            RANDOM.nextBytes(bytes);
            token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        }
        conversations.share(conversationId, token, Instant.now());
        return token;
    }

    /** The old link stops working for good. */
    public void stop(UUID userId, UUID conversationId) {
        chats.get(userId, conversationId);
        conversations.share(conversationId, null, null);
    }

    public SharedChat open(String token) {
        Conversation conversation = conversations.findByShareToken(token).orElseThrow(ShareService::gone);
        if (users.findById(conversation.getUserId()).filter(User::isActive).isEmpty()) {
            throw gone();
        }
        CodeRepo repo = repos.findById(conversation.getRepoId()).orElseThrow(ShareService::gone);
        List<MessageView> shown = history.list(conversation).stream()
                .filter(message -> !message.createdAt().isAfter(conversation.getSharedAt())).toList();
        return new SharedChat(conversation.getTitle(), repo.getOwner(), repo.getName(), conversation.getSharedAt(),
                shown);
    }

    private static NotFoundException gone() {
        return new NotFoundException("This link does not work any more");
    }
}
