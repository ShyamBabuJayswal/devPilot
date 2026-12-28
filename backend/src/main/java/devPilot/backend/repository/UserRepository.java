package devPilot.backend.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import devPilot.backend.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByGitHubID(Long gitHubID);

    Optional<User> findByGoogleId(String googleId);

    Optional<User> findByEmail(String email);

    /** For Google users, the username is their email address. */
    boolean existsByGoogleIdIsNotNullAndUserNameIgnoreCase(String email);

    long countByActiveTrue();

    /** Returns 0 when this user has added a repo since that moment. One update, so two requests cannot both pass. */
    @Transactional
    @Modifying
    @Query("""
            update User u set u.lastRepoAddedAt = :now
            where u.id = :id and (u.lastRepoAddedAt is null or u.lastRepoAddedAt <= :since)""")
    int claimNewRepo(UUID id, Instant now, Instant since);

    @Transactional
    @Modifying
    @Query("update User u set u.lastRepoAddedAt = null where u.id = :id")
    void releaseNewRepo(UUID id);
}
