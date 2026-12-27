package devPilot.backend.repository;

import java.util.Optional;
import java.util.UUID;

import devPilot.backend.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByGitHubID(Long gitHubID);

    Optional<User> findByGoogleId(String googleId);

    Optional<User> findByEmail(String email);

    /** For Google users, the username is their email address. */
    boolean existsByGoogleIdIsNotNullAndUserNameIgnoreCase(String email);

    long countByActiveTrue();
}
