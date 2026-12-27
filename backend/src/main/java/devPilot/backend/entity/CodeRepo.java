package devPilot.backend.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.*;
import lombok.*;

/** A public GitHub repository that one user has added. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Table(name = "code_repos",
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "github_repo_id"}))
public class CodeRepo {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "github_repo_id", nullable = false)
    private Long githubRepoId;

    @Column(nullable = false, length = 100)
    private String owner;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(length = 100)
    private String language;

    @Column(nullable = false)
    private int stars;

    @Column(name = "commit_sha", length = 64)
    private String commitSha;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RepoStatus status;

    /** The AI that made this repo's embeddings. */
    @Enumerated(EnumType.STRING)
    @Column(name = "embedding_provider", length = 20)
    private AiProvider embeddingProvider;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "file_count", nullable = false)
    private int fileCount;

    @Column(name = "total_chunks", nullable = false)
    private int totalChunks;

    @Column(name = "indexed_chunks", nullable = false)
    private int indexedChunks;

    /** True when size limits meant that some files were left out. */
    @Column(nullable = false)
    private boolean truncated;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
