package devPilot.backend.services;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneOffset;

import devPilot.backend.config.AppProperties;
import devPilot.backend.exceptions.BudgetExceededException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Keeps OpenAI spending under the monthly limit. The estimated cost is reserved before each request
 * and corrected afterwards, so requests running at the same time cannot pass the limit together.
 * Amounts are in billionths of a dollar, because one request can cost far less than a cent.
 */
@Service
@RequiredArgsConstructor
public class BudgetService {
    private static final BigDecimal NANOS = BigDecimal.valueOf(1_000_000_000L);

    private final JdbcTemplate jdbc;
    private final AppProperties properties;

    public record Reservation(String month, long nanos) {
    }

    public record Usage(String month, BigDecimal spentUsd, BigDecimal limitUsd) {
    }

    @PostConstruct
    void createTable() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS openai_spending (
                    month VARCHAR(7) PRIMARY KEY,
                    spent_nanos BIGINT NOT NULL
                )""");
    }

    public Reservation reserve(long estimatedNanos) {
        String month = currentMonth();
        jdbc.update("INSERT INTO openai_spending VALUES (?, 0) ON CONFLICT DO NOTHING", month);
        int updated = jdbc.update("""
                UPDATE openai_spending SET spent_nanos = spent_nanos + ?
                WHERE month = ? AND spent_nanos + ? <= ?""",
                estimatedNanos, month, estimatedNanos, limitNanos());
        if (updated == 0) {
            throw new BudgetExceededException();
        }
        return new Reservation(month, estimatedNanos);
    }

    /** Replaces the reserved estimate with the real cost. */
    public void settle(Reservation reservation, long actualNanos) {
        jdbc.update("UPDATE openai_spending SET spent_nanos = spent_nanos + ? WHERE month = ?",
                actualNanos - reservation.nanos(), reservation.month());
    }

    public Usage usage() {
        String month = currentMonth();
        long spent = jdbc.queryForList("SELECT spent_nanos FROM openai_spending WHERE month = ?", Long.class, month)
                .stream().findFirst().orElse(0L);
        return new Usage(month, BigDecimal.valueOf(spent).divide(NANOS), properties.budget().monthlyLimitUsd());
    }

    public long chatCost(long inputTokens, long outputTokens) {
        return cost(inputTokens, properties.budget().chatInputUsdPerMillion())
                + cost(outputTokens, properties.budget().chatOutputUsdPerMillion());
    }

    public long embeddingCost(long tokens) {
        return cost(tokens, properties.budget().embeddingUsdPerMillion());
    }

    /** A high guess on purpose: code averages about 3 to 4 characters per token. */
    public static long estimateTokens(long characters) {
        return characters / 2 + 1;
    }

    private static long cost(long tokens, BigDecimal usdPerMillion) {
        // tokens * usd / 1M * 1B nanos = tokens * usd * 1000
        return usdPerMillion.multiply(BigDecimal.valueOf(tokens * 1000)).longValue();
    }

    private long limitNanos() {
        return properties.budget().monthlyLimitUsd().multiply(NANOS).longValue();
    }

    private static String currentMonth() {
        return YearMonth.now(ZoneOffset.UTC).toString();
    }
}
