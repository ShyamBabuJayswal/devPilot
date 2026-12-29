package devPilot.backend.services;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import devPilot.backend.config.AppProperties;
import devPilot.backend.dto.Dtos.ChatLimits;
import devPilot.backend.exceptions.ApiException;
import devPilot.backend.repository.ConversationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Decides how long chats stay. A chat is deleted some time after its last question, unless its user keeps it, and each
 * user has room for a limited number of chats.
 */
@Component
@RequiredArgsConstructor
public class ChatRetention {
    private static final Duration BETWEEN_CLEANINGS = Duration.ofHours(1);

    private final ConversationRepository conversations;
    private final AnswerCache answers;
    private final AppProperties properties;
    private final JdbcTemplate jdbc;
    private final AtomicReference<Instant> lastCleaned = new AtomicReference<>(Instant.EPOCH);

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        // Chats from before there was a time limit get the full time from now on.
        jdbc.update("""
                UPDATE conversations SET expires_at = now() + make_interval(days => ?)
                WHERE expires_at IS NULL AND NOT kept""", properties.chat().keepDays());
        cleanIfDue();
    }

    /** Runs while people use their chats, so that the database is not woken up only for this. */
    public void cleanIfDue() {
        Instant last = lastCleaned.get();
        Instant now = Instant.now();
        if (last.plus(BETWEEN_CLEANINGS).isBefore(now) && lastCleaned.compareAndSet(last, now)) {
            clean();
        }
    }

    void clean() {
        jdbc.update("DELETE FROM conversations WHERE NOT kept AND expires_at < now()");
        // Also the answer that was still being written when somebody deleted its chat.
        jdbc.update("""
                DELETE FROM chat_messages m
                WHERE NOT EXISTS (SELECT 1 FROM conversations c WHERE c.id = m.conversation_id)""");
        answers.removeOld();
    }

    Instant nextExpiry() {
        return Instant.now().plus(Duration.ofDays(properties.chat().keepDays()));
    }

    /** Starts the time again, and moves the chat to the top of the list. */
    void used(UUID conversationId) {
        conversations.touch(conversationId, Instant.now(), nextExpiry());
    }

    /** Deletes the oldest chats that are not kept, until there is room for one more. */
    void makeRoom(UUID userId) {
        jdbc.update("""
                WITH gone AS (DELETE FROM conversations WHERE id IN (
                    SELECT id FROM conversations WHERE user_id = ? AND NOT kept ORDER BY updated_at DESC, id
                    OFFSET greatest(0, ? - (SELECT count(*) FROM conversations WHERE user_id = ? AND kept)))
                    RETURNING id)
                DELETE FROM chat_messages WHERE conversation_id IN (SELECT id FROM gone)""",
                userId, properties.chat().maxChats() - 1, userId);
    }

    ChatLimits limits(UUID userId) {
        AppProperties.Chat chat = properties.chat();
        return jdbc.queryForObject("""
                SELECT count(*), count(*) FILTER (WHERE kept),
                    (SELECT title FROM conversations WHERE user_id = ? AND NOT kept ORDER BY updated_at, id DESC LIMIT 1)
                FROM conversations WHERE user_id = ?""",
                (row, n) -> new ChatLimits(chat.keepDays(), row.getInt(1), chat.maxChats(), row.getInt(2),
                        chat.maxKept(), row.getInt(1) >= chat.maxChats() ? row.getString(3) : null),
                userId, userId);
    }

    /** The chat must belong to this user. */
    void keep(UUID userId, UUID conversationId) {
        int changed = jdbc.update("""
                UPDATE conversations SET kept = true WHERE id = ? AND (kept OR
                    (SELECT count(*) FROM conversations WHERE user_id = ? AND kept) < ?)""",
                conversationId, userId, properties.chat().maxKept());
        if (changed == 0) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "You can keep %d chats. Stop keeping another one first.".formatted(properties.chat().maxKept()));
        }
    }

    void stopKeeping(UUID conversationId) {
        jdbc.update("""
                UPDATE conversations SET kept = false, expires_at = now() + make_interval(days => ?)
                WHERE id = ? AND kept""", properties.chat().keepDays(), conversationId);
    }
}
