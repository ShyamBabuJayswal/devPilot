package devPilot.backend.services;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import devPilot.backend.dto.Dtos.FileView;
import devPilot.backend.entity.CodeRepo;
import devPilot.backend.entity.RepoStatus;
import devPilot.backend.entity.User;
import devPilot.backend.exceptions.ApiException;
import devPilot.backend.exceptions.NotFoundException;
import devPilot.backend.github.GithubClient;
import devPilot.backend.github.RepoUrl;
import devPilot.backend.rag.ChunkStore;
import devPilot.backend.repository.ChatMessageRepository;
import devPilot.backend.repository.CodeRepoRepository;
import devPilot.backend.repository.ConversationRepository;
import devPilot.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RepoService {
    /** The most files the 3D view can show. */
    private static final int MAX_FILES = 240;
    private static final Duration TIME_BETWEEN_REPOS = Duration.ofDays(1);

    private final CodeRepoRepository repos;
    private final ConversationRepository conversations;
    private final ChatMessageRepository messages;
    private final UserService users;
    private final UserRepository userRepository;
    private final GithubClient github;
    private final IndexingService indexing;
    private final ChunkStore chunks;

    public List<CodeRepo> list(UUID userId) {
        return repos.findByUserIdOrderByCreatedAtDesc(userId);
    }

    public CodeRepo get(UUID userId, UUID repoId) {
        return repos.findByIdAndUserId(repoId, userId)
                .orElseThrow(() -> new NotFoundException("Repo not found"));
    }

    /** The indexed files, in path order. */
    public List<FileView> files(UUID userId, UUID repoId) {
        return files(get(userId, repoId));
    }

    public List<FileView> files(CodeRepo repo) {
        return chunks.files(repo.getId(), MAX_FILES);
    }

    public CodeRepo add(UUID userId, String link) {
        RepoUrl url = RepoUrl.parse(link);
        String token = token(userId);
        GithubClient.RepoInfo info = github.getRepo(url, token);
        if (repos.existsByUserIdAndGithubRepoId(userId, info.id())) {
            throw alreadyAdded();
        }
        String sha = github.latestCommit(info, token);
        claimNewRepo(userId);
        CodeRepo repo;
        try {
            repo = repos.save(CodeRepo.builder()
                    .userId(userId)
                    .githubRepoId(info.id())
                    .owner(info.owner())
                    .name(info.name())
                    .description(info.description())
                    .language(info.language())
                    .stars(info.stars())
                    .status(RepoStatus.PENDING)
                    .build());
        } catch (DataIntegrityViolationException ex) {
            throw alreadyAdded(); // The same link was sent twice at the same moment.
        }
        indexing.start(repo.getId(), sha);
        return repo;
    }

    /** Downloads the latest code and indexes it again. Also used to retry after a failure. */
    public CodeRepo reindex(UUID userId, UUID repoId) {
        CodeRepo repo = get(userId, repoId);
        String token = token(userId);
        GithubClient.RepoInfo info = github.getRepo(new RepoUrl(repo.getOwner(), repo.getName()), token);
        String sha = github.latestCommit(info, token);
        if (repos.markPending(repoId, List.of(RepoStatus.READY, RepoStatus.FAILED)) == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "This repo is already being indexed");
        }
        indexing.start(repoId, sha);
        return get(userId, repoId);
    }

    @Transactional
    public void delete(UUID userId, UUID repoId) {
        CodeRepo repo = get(userId, repoId);
        messages.deleteByRepo(repoId);
        conversations.deleteByRepo(repoId);
        repos.delete(repo); // The database removes its chunks too.
    }

    /** Everyone shares the free AI limit, so each user may add one new repo a day. The admin may add more. */
    private void claimNewRepo(UUID userId) {
        User user = users.requiredById(userId);
        Instant now = Instant.now();
        if (users.isAdmin(user) || userRepository.claimNewRepo(userId, now, now.minus(TIME_BETWEEN_REPOS)) > 0) {
            return;
        }
        Instant last = users.requiredById(userId).getLastRepoAddedAt();
        long minutes = last == null ? 0 : Duration.between(now, last.plus(TIME_BETWEEN_REPOS)).toMinutes();
        long hours = Math.max(1, (minutes + 59) / 60);
        throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "You can add one new repo a day. Try again in "
                + (hours == 1 ? "1 hour" : hours + " hours") + ".");
    }

    /** Reads an issue of this repo from GitHub. */
    public GithubClient.Issue issue(UUID userId, CodeRepo repo, long number) {
        return github.getIssue(new RepoUrl(repo.getOwner(), repo.getName()), number, token(userId));
    }

    private String token(UUID userId) {
        return users.decryptAccessToken(users.requiredById(userId));
    }

    private static ApiException alreadyAdded() {
        return new ApiException(HttpStatus.CONFLICT, "You have already added this repo");
    }
}
