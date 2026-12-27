package devPilot.backend.repository;

import java.util.List;
import java.util.UUID;

import devPilot.backend.entity.ChatMessage;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {

    List<ChatMessage> findByConversationIdOrderByCreatedAt(UUID conversationId);

    List<ChatMessage> findByConversationIdOrderByCreatedAtDesc(UUID conversationId, Limit limit);

    @Modifying
    @Query("delete from ChatMessage m where m.conversationId = :conversationId")
    void deleteByConversation(UUID conversationId);

    @Modifying
    @Query("""
            delete from ChatMessage m where m.conversationId in
            (select c.id from Conversation c where c.repoId = :repoId)""")
    void deleteByRepo(UUID repoId);
}
