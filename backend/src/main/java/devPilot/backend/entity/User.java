package devPilot.backend.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.*;
import lombok.*;

/** A person who logs in with GitHub, with Google, or with an email address and a password. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "users")
@Builder
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "github_id", unique = true)
    private Long gitHubID;

    @Column(name = "google_id", unique = true, length = 100)
    private String googleId;

    /** In lower case. Only set for people who log in with a password. */
    @Column(unique = true, length = 100)
    private String email;

    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    /** Logins from before this moment have ended. */
    @Column(name = "password_changed_at")
    private Instant passwordChangedAt;

    /** The GitHub username, or the email address of anyone else. */
    @Column(name = "github_username", nullable = false, length = 100)
    private String userName;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "avatar_url", length = 500)
    private String avatarUrl;

    /** Encrypted. Other users have none, because DevPilot only calls GitHub. */
    @Column(name = "access_token", columnDefinition = "TEXT")
    private String accessToken;

    @Column(name = "token_scops", length = 500)
    private String tokenScopes;

    /** False when the admin has deactivated this account. */
    @Builder.Default
    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    /** Everyone shares the free AI limit, so each user may add one new repo a day. */
    @Column(name = "last_repo_added_at")
    private Instant lastRepoAddedAt;

    /** True only while the login that created this account is being handled. */
    @Transient
    private boolean newAccount;

    public String provider() {
        return gitHubID != null ? "GITHUB" : googleId != null ? "GOOGLE" : "EMAIL";
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
