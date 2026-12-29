package devPilot.backend.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import devPilot.backend.entity.Conversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    List<Conversation> findByRepoIdAndUserIdOrderByUpdatedAtDesc(UUID repoId, UUID userId);

    Optional<Conversation> findByIdAndUserId(UUID id, UUID userId);

    Optional<Conversation> findByShareToken(String shareToken);

    /** Moves a chat to the top of the list. Only these columns, so that a chat that is being shared stays shared. */
    @Transactional
    @Modifying
    @Query("update Conversation c set c.updatedAt = :now, c.expiresAt = :expiresAt where c.id = :id")
    void touch(UUID id, Instant now, Instant expiresAt);

    @Transactional
    @Modifying
    @Query("update Conversation c set c.shareToken = :token, c.sharedAt = :now where c.id = :id")
    void share(UUID id, String token, Instant now);

    @Modifying
    @Query("delete from Conversation c where c.repoId = :repoId")
    void deleteByRepo(UUID repoId);
}
