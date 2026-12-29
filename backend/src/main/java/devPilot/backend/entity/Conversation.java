package devPilot.backend.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Table(name = "conversations", indexes = @Index(columnList = "repo_id, updated_at"))
public class Conversation {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "repo_id", nullable = false)
    private UUID repoId;

    /** The AI that answers this chat. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private AiProvider provider;

    @Column(nullable = false, length = 120)
    private String title;

    /** The secret part of the link to this chat. Null while it is not shared. */
    @Column(name = "share_token", length = 40, unique = true)
    private String shareToken;

    /** The link shows only the messages up to this moment. */
    @Column(name = "shared_at")
    private Instant sharedAt;

    /** Kept chats are not deleted by themselves. */
    @ColumnDefault("false")
    @Column(nullable = false)
    private boolean kept;

    /** When the chat is deleted, unless it is kept. Every question moves this. */
    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }
}
