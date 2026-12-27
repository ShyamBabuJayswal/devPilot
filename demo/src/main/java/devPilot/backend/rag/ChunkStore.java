package devPilot.backend.rag;

import java.util.List;
import java.util.UUID;

import devPilot.backend.dto.Dtos.FileView;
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

    private static String toVector(float[] values) {
        return java.util.Arrays.toString(values);
    }
}
