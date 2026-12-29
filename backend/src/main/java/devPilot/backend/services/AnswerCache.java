package devPilot.backend.services;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

import devPilot.backend.config.MemoryCache;
import devPilot.backend.dto.Dtos.Source;
import devPilot.backend.entity.CodeRepo;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Answers to questions that somebody has already asked about the same version of a public repo. They come from memory
 * first and then from the database. Only a fingerprint of the question is stored, and never who asked it.
 */
@Component
@RequiredArgsConstructor
public class AnswerCache {
    private static final int DAYS = 7;
    private static final int MAX_ROWS = 2000;

    private final RepoReader reader;
    private final JdbcTemplate jdbc;
    private final MemoryCache<String, Answer> memory = new MemoryCache<>(200, Duration.ofHours(1));

    public record Answer(String content, List<Source> sources) {
    }

    @PostConstruct
    void createTable() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS answer_cache (
                    github_repo_id BIGINT NOT NULL,
                    commit_sha VARCHAR(64) NOT NULL,
                    question CHAR(64) NOT NULL,
                    content TEXT NOT NULL,
                    sources TEXT NOT NULL,
                    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
                    PRIMARY KEY (github_repo_id, commit_sha, question)
                )""");
    }

    /** Null when nobody has asked this yet. */
    public Answer find(CodeRepo repo, String question, boolean deep) {
        String fingerprint = fingerprint(question, deep);
        Answer answer = memory.get(key(repo, fingerprint));
        if (answer == null) {
            answer = jdbc.query("""
                    SELECT content, sources FROM answer_cache WHERE github_repo_id = ? AND commit_sha = ?
                    AND question = ? AND created_at > now() - make_interval(days => ?)""",
                    (row, n) -> new Answer(row.getString(1),
                            reader.withCode(repo.getId(), reader.fromJson(row.getString(2)))),
                    repo.getGithubRepoId(), repo.getCommitSha(), fingerprint, DAYS).stream().findFirst().orElse(null);
            if (answer != null) {
                memory.put(key(repo, fingerprint), answer);
            }
        }
        return answer;
    }

    public void save(CodeRepo repo, String question, boolean deep, Answer answer) {
        remember(repo, question, deep, answer);
        jdbc.update("""
                INSERT INTO answer_cache (github_repo_id, commit_sha, question, content, sources) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (github_repo_id, commit_sha, question) DO UPDATE SET content = excluded.content,
                    sources = excluded.sources, created_at = now()""",
                repo.getGithubRepoId(), repo.getCommitSha(), fingerprint(question, deep), answer.content(),
                reader.toJson(answer.sources()));
    }

    /** Keeps the answer in memory only. */
    public void remember(CodeRepo repo, String question, boolean deep, Answer answer) {
        memory.put(key(repo, fingerprint(question, deep)), answer);
    }

    void removeOld() {
        jdbc.update("DELETE FROM answer_cache WHERE created_at < now() - make_interval(days => ?)", DAYS);
        jdbc.update("""
                DELETE FROM answer_cache WHERE created_at < (
                    SELECT created_at FROM answer_cache ORDER BY created_at DESC OFFSET ? LIMIT 1)""", MAX_ROWS - 1);
    }

    /** Forgets what is in memory, for tests. */
    public void reset() {
        memory.clear();
    }

    private static String key(CodeRepo repo, String fingerprint) {
        return repo.getGithubRepoId() + "@" + repo.getCommitSha() + "@" + fingerprint;
    }

    /** The same for questions that differ only in capital letters, spaces or the question mark at the end. */
    static String fingerprint(String question, boolean deep) {
        String same = Normalizer.normalize(question, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ").replaceAll("[\\s?!.…।]+$", "").strip();
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(((deep ? "deep:" : "normal:") + same).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
