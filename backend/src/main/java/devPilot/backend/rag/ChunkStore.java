package devPilot.backend.rag;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import devPilot.backend.dto.Dtos.FileView;
import devPilot.backend.entity.AiProvider;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Stores code chunks and their embeddings in Postgres with pgvector. */
@Component
@DependsOn("entityManagerFactory") // Hibernate creates code_repos, which code_chunks refers to.
@RequiredArgsConstructor
public class ChunkStore {
    /** The size of a text-embedding-3-small vector. Gemini is asked for the same size. */
    public static final int DIMENSIONS = 1536;

    private static final int MAX_REUSED = 2000;

    private final JdbcTemplate jdbc;

    @PostConstruct
    void createTable() {
        jdbc.execute("CREATE EXTENSION IF NOT EXISTS vector");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS code_chunks (
                    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                    repo_id UUID NOT NULL REFERENCES code_repos(id) ON DELETE CASCADE,
                    path TEXT NOT NULL,
                    start_line INT NOT NULL,
                    end_line INT NOT NULL,
                    content TEXT NOT NULL,
                    embedding vector(%d) NOT NULL
                )""".formatted(DIMENSIONS));
        // Each search looks at one repo (a few thousand rows), so an exact scan is fast and most accurate.
        jdbc.execute("CREATE INDEX IF NOT EXISTS code_chunks_repo_idx ON code_chunks (repo_id)");
    }

    public void save(UUID repoId, List<CodeChunk> chunks, List<float[]> embeddings) {
        List<Object[]> rows = new java.util.ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            CodeChunk chunk = chunks.get(i);
            rows.add(new Object[] {repoId, chunk.path(), chunk.startLine(), chunk.endLine(),
                    chunk.content(), toVector(embeddings.get(i))});
        }
        jdbc.batchUpdate("""
                INSERT INTO code_chunks (repo_id, path, start_line, end_line, content, embedding)
                VALUES (?, ?, ?, ?, ?, ?::vector)""", rows);
    }

    /**
     * Embeddings that this AI has already made for the same public repo, by embedding text. They come from this
     * copy of the repo and from the newest finished copy of any other user.
     */
    public Map<String, float[]> existingEmbeddings(UUID repoId, long githubRepoId, AiProvider provider) {
        Map<String, float[]> found = new HashMap<>();
        jdbc.query("""
                SELECT c.path, c.content, c.embedding::text FROM code_chunks c JOIN code_repos r ON r.id = c.repo_id
                WHERE r.embedding_provider = ? AND (r.id = ? OR r.id = (
                    SELECT o.id FROM code_repos o
                    WHERE o.github_repo_id = ? AND o.id <> ? AND o.status = 'READY' AND o.embedding_provider = ?
                    ORDER BY o.created_at DESC LIMIT 1))
                LIMIT ?""",
                row -> {
                    found.put(new CodeChunk(row.getString(1), 0, 0, row.getString(2)).embeddingText(),
                            fromVector(row.getString(3)));
                }, provider.name(), repoId, githubRepoId, repoId, provider.name(), MAX_REUSED);
        return found;
    }

    public List<CodeChunk> search(UUID repoId, float[] query, int limit) {
        return jdbc.query("""
                SELECT path, start_line, end_line, content FROM code_chunks
                WHERE repo_id = ? ORDER BY embedding <=> ?::vector LIMIT ?""",
                (row, n) -> new CodeChunk(row.getString(1), row.getInt(2), row.getInt(3), row.getString(4)),
                repoId, toVector(query), limit);
    }

    /** Finds chunks that share words with the question. Used when no embedding can be made for it. */
    public List<CodeChunk> searchWords(UUID repoId, String question, int limit) {
        return jdbc.query("""
                SELECT path, start_line, end_line, content FROM code_chunks,
                    (SELECT replace(plainto_tsquery('simple', ?)::text, '&', '|')::tsquery AS words) q
                WHERE repo_id = ?
                ORDER BY ts_rank(to_tsvector('simple', path || ' ' || content), words) DESC, id LIMIT ?""",
                (row, n) -> new CodeChunk(row.getString(1), row.getInt(2), row.getInt(3), row.getString(4)),
                question, repoId, limit);
    }

    /** The parts of one file, in order. */
    public List<CodeChunk> file(UUID repoId, String path) {
        return jdbc.query("""
                SELECT path, start_line, end_line, content FROM code_chunks
                WHERE repo_id = ? AND path = ? ORDER BY start_line""",
                (row, n) -> new CodeChunk(row.getString(1), row.getInt(2), row.getInt(3), row.getString(4)),
                repoId, path);
    }

    /** The parts of these files, if the repo still has this version of the code. */
    public List<CodeChunk> inVersion(UUID repoId, String commitSha, List<String> paths) {
        return jdbc.query("""
                SELECT c.path, c.start_line, c.end_line, c.content FROM code_chunks c JOIN code_repos r ON r.id = c.repo_id
                WHERE r.id = ? AND r.commit_sha = ? AND c.path = ANY (?)""",
                (row, n) -> new CodeChunk(row.getString(1), row.getInt(2), row.getInt(3), row.getString(4)),
                repoId, commitSha, paths.toArray(String[]::new));
    }

    /** The indexed file with this path, or the only one whose path ends with it. Null if there is none. */
    public String findPath(UUID repoId, String path) {
        List<String> found = jdbc.queryForList("""
                SELECT DISTINCT path, path = ? AS same FROM code_chunks
                WHERE repo_id = ? AND (path = ? OR right(path, length(?) + 1) = '/' || ?)
                ORDER BY same DESC LIMIT 2""", path, repoId, path, path, path)
                .stream().map(row -> (String) row.get("path")).toList();
        return found.size() == 1 || !found.isEmpty() && found.getFirst().equals(path) ? found.getFirst() : null;
    }

    /** The first lines of every file. They hold its imports, which show how files belong together. */
    public List<CodeChunk> beginnings(UUID repoId, int characters) {
        return jdbc.query("""
                SELECT DISTINCT ON (path) path, start_line, end_line, left(content, ?) FROM code_chunks
                WHERE repo_id = ? ORDER BY path, start_line""",
                (row, n) -> new CodeChunk(row.getString(1), row.getInt(2), row.getInt(3), row.getString(4)),
                characters, repoId);
    }

    public List<String> paths(UUID repoId, int limit) {
        return jdbc.queryForList("""
                SELECT path FROM (SELECT DISTINCT path FROM code_chunks WHERE repo_id = ?) p
                ORDER BY length(path) - length(replace(path, '/', '')), path LIMIT ?""",
                String.class, repoId, limit);
    }

    public List<FileView> files(UUID repoId, int limit) {
        return jdbc.query("""
                SELECT path, max(end_line) FROM code_chunks WHERE repo_id = ?
                GROUP BY path ORDER BY path LIMIT ?""",
                (row, n) -> new FileView(row.getString(1), row.getInt(2)), repoId, limit);
    }

    public void deleteByRepo(UUID repoId) {
        jdbc.update("DELETE FROM code_chunks WHERE repo_id = ?", repoId);
    }

    private static float[] fromVector(String text) {
        String[] parts = text.substring(1, text.length() - 1).split(",");
        float[] values = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            values[i] = Float.parseFloat(parts[i]);
        }
        return values;
    }

    private static String toVector(float[] values) {
        return java.util.Arrays.toString(values);
    }
}
