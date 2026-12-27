package devPilot.backend.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import devPilot.backend.entity.Conversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    List<Conversation> findByRepoIdAndUserIdOrderByUpdatedAtDesc(UUID repoId, UUID userId);

    Optional<Conversation> findByIdAndUserId(UUID id, UUID userId);

    @Modifying
    @Query("delete from Conversation c where c.repoId = :repoId")
    void deleteByRepo(UUID repoId);
}
