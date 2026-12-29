package devPilot.backend.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import devPilot.backend.entity.AiProvider;
import devPilot.backend.entity.CodeRepo;
import devPilot.backend.entity.RepoStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface CodeRepoRepository extends JpaRepository<CodeRepo, UUID> {

    List<CodeRepo> findByUserIdOrderByCreatedAtDesc(UUID userId);

    Optional<CodeRepo> findByIdAndUserId(UUID id, UUID userId);

    /** The admin's copy of a repo, when it can be asked about. */
    @Query("""
            select r from CodeRepo r, User u where u.id = r.userId and u.gitHubID = :githubId
            and lower(r.owner) = lower(:owner) and lower(r.name) = lower(:name)
            and r.status = devPilot.backend.entity.RepoStatus.READY""")
    List<CodeRepo> findReadyByGithubUser(Long githubId, String owner, String name);

    boolean existsByUserIdAndGithubRepoId(UUID userId, Long githubRepoId);

    /** Returns 1 only for the caller that moved the repo to PENDING, so it is never indexed twice at once. */
    @Transactional
    @Modifying
    @Query("""
            update CodeRepo r set r.status = devPilot.backend.entity.RepoStatus.PENDING, r.errorMessage = null
            where r.id = :id and r.status in :finished""")
    int markPending(UUID id, Collection<RepoStatus> finished);

    @Transactional
    @Modifying
    @Query("update CodeRepo r set r.status = :status where r.id = :id")
    int updateStatus(UUID id, RepoStatus status);

    @Transactional
    @Modifying
    @Query("""
            update CodeRepo r set r.status = devPilot.backend.entity.RepoStatus.INDEXING, r.commitSha = :sha,
            r.fileCount = :files, r.totalChunks = :chunks, r.indexedChunks = 0, r.truncated = :truncated,
            r.embeddingProvider = :provider
            where r.id = :id""")
    int startIndexing(UUID id, String sha, int files, int chunks, boolean truncated, AiProvider provider);

    /** Returns 0 when the repo was deleted while it was being indexed. */
    @Transactional
    @Modifying
    @Query("update CodeRepo r set r.indexedChunks = :indexed where r.id = :id")
    int updateProgress(UUID id, int indexed);

    @Transactional
    @Modifying
    @Query("""
            update CodeRepo r set r.status = devPilot.backend.entity.RepoStatus.FAILED, r.errorMessage = :message
            where r.id = :id""")
    int markFailed(UUID id, String message);

    @Transactional
    @Modifying
    @Query("""
            update CodeRepo r set r.status = devPilot.backend.entity.RepoStatus.FAILED,
            r.errorMessage = 'Indexing was interrupted. Please try again.' where r.status in :running""")
    int failInterrupted(Collection<RepoStatus> running);
}
