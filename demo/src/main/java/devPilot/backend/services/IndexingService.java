package devPilot.backend.services;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import devPilot.backend.ai.AiModels;
import devPilot.backend.ai.GeminiLimitException;
import devPilot.backend.ai.GeminiLimits;
import devPilot.backend.config.AppProperties;
import devPilot.backend.entity.AiProvider;
import devPilot.backend.entity.CodeRepo;
import devPilot.backend.entity.RepoStatus;
import devPilot.backend.exceptions.ApiException;
import devPilot.backend.exceptions.BadRequestException;
import devPilot.backend.github.GithubClient;
import devPilot.backend.rag.ChunkStore;
import devPilot.backend.rag.CodeChunk;
import devPilot.backend.rag.CodeChunker;
import devPilot.backend.rag.EmbeddingService;
import devPilot.backend.repository.CodeRepoRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

/** Downloads a repo, splits it into chunks and stores their embeddings, in the background. */
@Slf4j
@Service
@RequiredArgsConstructor
public class IndexingService {
    private static final int BATCH_SIZE = 64;
    /** Small enough for the free limit on tokens per minute. */
    private static final int GEMINI_BATCH_SIZE = 16;

    private final CodeRepoRepository repos;
    private final GithubClient github;
    private final CodeChunker chunker;
    private final EmbeddingService embeddings;
    private final AiUsageService aiUsage;
    private final ChunkStore chunkStore;
    private final AiModels models;
    private final GeminiLimits limits;
    private final AppProperties properties;
    private final ThreadPoolTaskExecutor indexingExecutor;

    /** Nothing can still be running when the app has just started. */
    @EventListener(ApplicationReadyEvent.class)
    void failInterruptedRepos() {
        repos.failInterrupted(List.of(RepoStatus.PENDING, RepoStatus.DOWNLOADING, RepoStatus.INDEXING));
    }

    /** The repo must already be saved with the PENDING status. */
    public void start(UUID repoId, String commitSha) {
        try {
            indexingExecutor.execute(() -> run(repoId, commitSha));
        } catch (TaskRejectedException ex) {
            repos.markFailed(repoId, "Too many repos are being indexed. Please try again soon.");
        }
    }

    private void run(UUID repoId, String commitSha) {
        try {
            index(repoId, commitSha);
        } catch (ApiException | BadRequestException ex) {
            log.warn("Indexing repo {} failed: {}", repoId, ex.getMessage());
            repos.markFailed(repoId, ex.getMessage());
        } catch (Exception ex) {
            log.error("Indexing repo {} failed", repoId, ex);
            repos.markFailed(repoId, "Something went wrong while indexing. Please try again.");
        }
    }

    private void index(UUID repoId, String commitSha) {
        CodeRepo repo = repos.findById(repoId).orElse(null);
        if (repo == null) {
            return;
        }
        repos.updateStatus(repoId, RepoStatus.DOWNLOADING);
        GithubClient.Download download = github.download(repo.getOwner(), repo.getName(), commitSha);

        int maxChunks = properties.indexing().maxChunks();
        boolean truncated = download.truncated();
        int fileCount = 0;
        List<CodeChunk> chunks = new ArrayList<>();
        for (GithubClient.SourceFile file : download.files()) {
            List<CodeChunk> fileChunks = chunker.split(file.path(), file.content());
            if (chunks.size() + fileChunks.size() > maxChunks) {
                truncated = true;
                continue;
            }
            if (!fileChunks.isEmpty()) {
                fileCount++;
                chunks.addAll(fileChunks);
            }
        }
        if (chunks.isEmpty()) {
            throw new BadRequestException("No code or text files were found in this repo");
        }

        AiProvider provider = limits.choose(GeminiLimits.Use.EMBEDDING);
        try {
            embed(repo, commitSha, fileCount, chunks, truncated, provider);
        } catch (GeminiLimitException ex) {
            if (!models.configured(AiProvider.OPENAI)) {
                throw ex;
            }
            // Start over, because one repo cannot mix embeddings from two providers.
            embed(repo, commitSha, fileCount, chunks, truncated, AiProvider.OPENAI);
        }
    }

    private void embed(CodeRepo repo, String commitSha, int fileCount, List<CodeChunk> chunks, boolean truncated,
                       AiProvider provider) {
        UUID repoId = repo.getId();
        int batchSize = provider == AiProvider.GEMINI ? GEMINI_BATCH_SIZE : BATCH_SIZE;
        chunkStore.deleteByRepo(repoId);
        repos.startIndexing(repoId, commitSha, fileCount, chunks.size(), truncated, provider);
        for (int from = 0; from < chunks.size(); from += batchSize) {
            List<CodeChunk> batch = chunks.subList(from, Math.min(from + batchSize, chunks.size()));
            List<String> texts = batch.stream().map(CodeChunk::embeddingText).toList();
            List<float[]> vectors = embeddings.embedCode(provider, texts);
            aiUsage.addIndexing(repo.getUserId(), provider, texts.stream().mapToLong(String::length).sum());
            // Check first, so a deleted repo stops the work instead of failing on the foreign key.
            if (repos.updateProgress(repoId, from) == 0) {
                return;
            }
            chunkStore.save(repoId, batch, vectors);
            repos.updateProgress(repoId, from + batch.size());
        }
        repos.updateStatus(repoId, RepoStatus.READY);
    }
}
