package devPilot.backend.services;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import devPilot.backend.config.MemoryCache;
import devPilot.backend.dto.Dtos.MessageView;
import devPilot.backend.dto.Dtos.Source;
import devPilot.backend.entity.ChatMessage;
import devPilot.backend.entity.Conversation;
import devPilot.backend.repository.ChatMessageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** The messages of each chat. Open chats stay in memory, so a new question does not read them all again. */
@Component
@RequiredArgsConstructor
public class ChatHistory {
    private final ChatMessageRepository messages;
    private final RepoReader reader;
    private final MemoryCache<UUID, List<MessageView>> open = new MemoryCache<>(50, Duration.ofMinutes(10));
    /** A chat always gets the same lock, so that nobody reads it halfway through a change. */
    private final Object[] locks = IntStream.range(0, 32).mapToObj(i -> new Object()).toArray();

    /** Oldest first. The last answer comes with its code, which the 3D view shows. */
    public List<MessageView> list(Conversation chat) {
        synchronized (lock(chat.getId())) {
            List<MessageView> known = open.get(chat.getId());
            if (known == null) {
                known = new ArrayList<>(messages.findByConversationIdOrderByCreatedAt(chat.getId()).stream()
                        .map(message -> new MessageView(message.getId(), message.getRole(), message.getContent(),
                                reader.fromJson(message.getSources()), message.getCreatedAt(), false)).toList());
                if (!known.isEmpty() && !known.getLast().sources().isEmpty()) {
                    MessageView last = known.removeLast();
                    known.add(new MessageView(last.id(), last.role(), last.content(),
                            reader.withCode(chat.getRepoId(), last.sources()), last.createdAt(), false));
                }
                known = List.copyOf(known);
                open.put(chat.getId(), known);
            }
            return known;
        }
    }

    /** saved tells that the answer was not written for this question, but found in the cache. */
    MessageView add(Conversation chat, ChatMessage.Role role, String content, List<Source> sources, boolean saved) {
        synchronized (lock(chat.getId())) {
            ChatMessage message = messages.save(ChatMessage.builder()
                    .conversationId(chat.getId())
                    .role(role)
                    .content(content)
                    .sources(role == ChatMessage.Role.USER ? null : reader.toJson(sources))
                    .build());
            MessageView view = new MessageView(message.getId(), role, content, sources, message.getCreatedAt(), saved);
            open.change(chat.getId(), list -> {
                List<MessageView> longer = new ArrayList<>(list);
                longer.add(view);
                return List.copyOf(longer);
            });
            return view;
        }
    }

    void remove(Conversation chat, MessageView message) {
        synchronized (lock(chat.getId())) {
            messages.deleteById(message.id());
            open.change(chat.getId(), list -> list.stream()
                    .filter(other -> !other.id().equals(message.id())).toList());
        }
    }

    void forget(UUID conversationId) {
        open.remove(conversationId);
    }

    private Object lock(UUID conversationId) {
        return locks[Math.floorMod(conversationId.hashCode(), locks.length)];
    }
}
