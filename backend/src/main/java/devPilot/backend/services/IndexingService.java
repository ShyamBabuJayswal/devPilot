package devPilot.backend.services;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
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
import devPilot.backend.github.FileFilter;
import devPilot.backend.github.GithubClient;
import devPilot.backend.rag.ChunkStore;
import devPilot.backend.rag.CodeChunk;
import devPilot.backend.rag.CodeChunker;
import devPilot.backend.rag.EmbeddingService;
import devPilot.backend.repository.CodeRepoRepository;
import devPilot.backend.repository.UserRepository;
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
    /** About a quarter of Gemini's free limit on tokens per minute, so little of the limit stays unused. */
    private static final int GEMINI_BATCH_CHARS = 24_000;

    private final CodeRepoRepository repos;
    private final UserRepository users;
    private final GithubClient github;
    private final CodeChunker chunker;
    private final EmbeddingService embeddings;
    private final AiUsageService aiUsage;
    private final ChunkStore chunkStore;
    private final AiModels models;
    private final GeminiLimits limits;
    private final OverviewService overviews;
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
            overviews.prepare(repoId);
        } catch (GeminiLimitException ex) {
            log.warn("Indexing repo {} stopped at the free limit", repoId);
            repos.markFailed(repoId, "The free AI limit is used up for now. Try again later, and it continues from here.");
        } catch (BadRequestException ex) {
            // The repo cannot be used and cost nothing, so its user may add another one today.
            repos.findById(repoId).ifPresent(repo -> users.releaseNewRepo(repo.getUserId()));
            repos.markFailed(repoId, ex.getMessage());
        } catch (ApiException ex) {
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
        for (GithubClient.SourceFile file : mostUsefulFirst(download.files())) {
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
        Map<String, float[]> existing = chunkStore.existingEmbeddings(repoId, repo.getGithubRepoId(), provider);
        chunkStore.deleteByRepo(repoId);
        repos.startIndexing(repoId, commitSha, fileCount, chunks.size(), truncated, provider);

        // Unchanged code is saved first and costs nothing, also when an earlier try stopped halfway.
        List<CodeChunk> known = chunks.stream().filter(chunk -> existing.containsKey(chunk.embeddingText())).toList();
        if (!save(repoId, 0, known, known.stream().map(chunk -> existing.get(chunk.embeddingText())).toList())) {
            return;
        }
        int done = known.size();
        List<CodeChunk> changed = chunks.stream().filter(chunk -> !existing.containsKey(chunk.embeddingText())).toList();
        for (List<CodeChunk> batch : batches(changed, provider)) {
            List<String> texts = batch.stream().map(CodeChunk::embeddingText).toList();
            List<float[]> vectors = embeddings.embedCode(provider, texts);
            aiUsage.addIndexing(repo.getUserId(), provider, texts.stream().mapToLong(String::length).sum());
            if (!save(repoId, done, batch, vectors)) {
                return;
            }
            done += batch.size();
        }
        repos.updateStatus(repoId, RepoStatus.READY);
    }

    /** Returns false when the repo has been deleted. */
    private boolean save(UUID repoId, int done, List<CodeChunk> chunks, List<float[]> vectors) {
        // Check first, so a deleted repo stops the work instead of failing on the foreign key.
        if (repos.updateProgress(repoId, done) == 0) {
            return false;
        }
        if (!chunks.isEmpty()) {
            chunkStore.save(repoId, chunks, vectors);
            repos.updateProgress(repoId, done + chunks.size());
        }
        return true;
    }

    static List<List<CodeChunk>> batches(List<CodeChunk> chunks, AiProvider provider) {
        List<List<CodeChunk>> batches = new ArrayList<>();
        List<CodeChunk> batch = new ArrayList<>();
        int characters = 0;
        for (CodeChunk chunk : chunks) {
            int length = chunk.embeddingText().length();
            boolean tooLong = provider == AiProvider.GEMINI && characters + length > GEMINI_BATCH_CHARS;
            if (!batch.isEmpty() && (batch.size() == BATCH_SIZE || tooLong)) {
                batches.add(batch);
                batch = new ArrayList<>();
                characters = 0;
            }
            batch.add(chunk);
            characters += length;
        }
        if (!batch.isEmpty()) {
            batches.add(batch);
        }
        return batches;
    }

    /** When a repo is too large to read completely, the files that explain it best are read. */
    private static List<GithubClient.SourceFile> mostUsefulFirst(List<GithubClient.SourceFile> files) {
        return files.stream().sorted(Comparator.comparingInt(file -> FileFilter.rank(file.path()))).toList();
    }
}
