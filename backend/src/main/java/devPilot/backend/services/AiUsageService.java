package devPilot.backend.services;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.UUID;

import devPilot.backend.entity.AiProvider;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Counts how much AI each user uses per month. Tokens are estimated from the length of the text. */
@Service
@DependsOn("entityManagerFactory") // Hibernate creates users, which ai_usage refers to.
@RequiredArgsConstructor
public class AiUsageService {
    private final JdbcTemplate jdbc;
    private final BudgetService budget;

    @PostConstruct
    void createTable() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS ai_usage (
                    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                    month VARCHAR(7) NOT NULL,
                    provider VARCHAR(20) NOT NULL,
                    questions BIGINT NOT NULL,
                    tokens BIGINT NOT NULL,
                    cost_nanos BIGINT NOT NULL,
                    PRIMARY KEY (user_id, month, provider)
                )""");
        // Databases made before Google login required these two for every user.
        jdbc.execute("ALTER TABLE users ALTER COLUMN github_id DROP NOT NULL");
        jdbc.execute("ALTER TABLE users ALTER COLUMN access_token DROP NOT NULL");
    }

    public void addQuestion(UUID userId, AiProvider provider, long inputCharacters, long outputCharacters) {
        long input = tokens(inputCharacters);
        long output = tokens(outputCharacters);
        add(userId, provider, 1, input + output, provider == AiProvider.OPENAI ? budget.chatCost(input, output) : 0);
    }

    /** Free tokens that were not used for a question or for reading a repo. */
    public void addFree(UUID userId, long characters) {
        add(userId, AiProvider.GEMINI, 0, tokens(characters), 0);
    }

    public void addIndexing(UUID userId, AiProvider provider, long characters) {
        long tokens = tokens(characters);
        add(userId, provider, 0, tokens, provider == AiProvider.OPENAI ? budget.embeddingCost(tokens) : 0);
    }

    private void add(UUID userId, AiProvider provider, int questions, long tokens, long costNanos) {
        // Selecting from users means that nothing is saved for a user who has just been deleted.
        jdbc.update("""
                INSERT INTO ai_usage (user_id, month, provider, questions, tokens, cost_nanos)
                SELECT id, ?, ?, ?, ?, ? FROM users WHERE id = ?
                ON CONFLICT (user_id, month, provider) DO UPDATE SET
                    questions = ai_usage.questions + excluded.questions,
                    tokens = ai_usage.tokens + excluded.tokens,
                    cost_nanos = ai_usage.cost_nanos + excluded.cost_nanos""",
                currentMonth(), provider.name(), questions, tokens, costNanos, userId);
    }

    public static String currentMonth() {
        return YearMonth.now(ZoneOffset.UTC).toString();
    }

    private static long tokens(long characters) {
        return (characters + 3) / 4;
    }
}
