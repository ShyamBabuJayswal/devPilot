package devPilot.backend.services;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import devPilot.backend.config.AppProperties;
import devPilot.backend.entity.User;
import devPilot.backend.exceptions.BadRequestException;
import devPilot.backend.exceptions.NotFoundException;
import devPilot.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the one admin can see and do. The admin's own account cannot be deactivated or deleted. */
@Service
@RequiredArgsConstructor
public class AdminService {
    private final UserRepository userRepository;
    private final UserService users;
    private final AppProperties properties;
    private final JdbcTemplate jdbc;

    /** Questions, tokens and cost are for the current month. providerId is the permanent id at GitHub or Google. */
    public record UserRow(UUID id, String userName, String displayName, String avatarUrl, String provider,
                          String providerId, boolean active, boolean admin, Instant createdAt, Instant lastLoginAt, long repos,
                          long questions, long geminiTokens, long openAiTokens, BigDecimal openAiUsd) {
    }

    public List<UserRow> list() {
        Long adminId = properties.admin().githubId();
        return jdbc.query("""
                SELECT u.*, (SELECT count(*) FROM code_repos r WHERE r.user_id = u.id) AS repos,
                    coalesce(sum(a.questions), 0) AS questions,
                    coalesce(sum(a.tokens) FILTER (WHERE a.provider = 'GEMINI'), 0) AS gemini_tokens,
                    coalesce(sum(a.tokens) FILTER (WHERE a.provider = 'OPENAI'), 0) AS openai_tokens,
                    coalesce(sum(a.cost_nanos), 0) AS cost_nanos
                FROM users u LEFT JOIN ai_usage a ON a.user_id = u.id AND a.month = ?
                GROUP BY u.id ORDER BY u.created_at DESC""",
                (row, n) -> {
                    long githubId = row.getLong("github_id");
                    boolean github = !row.wasNull();
                    var lastLogin = row.getTimestamp("last_login_at");
                    return new UserRow(row.getObject("id", UUID.class), row.getString("github_username"),
                            row.getString("display_name"), row.getString("avatar_url"), github ? "GITHUB" : row.getString("google_id") != null ? "GOOGLE" : "EMAIL",
                            github ? String.valueOf(githubId) : row.getString("google_id"),
                            row.getBoolean("active"), github && adminId != null && adminId == githubId,
                            row.getTimestamp("created_at").toInstant(),
                            lastLogin == null ? null : lastLogin.toInstant(),
                            row.getLong("repos"), row.getLong("questions"), row.getLong("gemini_tokens"),
                            row.getLong("openai_tokens"), BigDecimal.valueOf(row.getLong("cost_nanos"), 9));
                }, AiUsageService.currentMonth());
    }

    @Transactional
    public void setActive(UUID userId, boolean active) {
        User user = changeable(userId);
        user.setActive(active);
        userRepository.save(user);
    }

    /** Removes the user and everything they made. They can sign up again later with a new, empty account. */
    @Transactional
    public void delete(UUID userId) {
        User user = changeable(userId);
        jdbc.update("""
                DELETE FROM chat_messages WHERE conversation_id IN
                (SELECT id FROM conversations WHERE user_id = ?)""", userId);
        jdbc.update("DELETE FROM conversations WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM code_repos WHERE user_id = ?", userId); // Its code chunks go with it.
        userRepository.delete(user); // Usage and help messages go with it.
    }

    private User changeable(UUID userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
        if (users.isAdmin(user)) {
            throw new BadRequestException("The admin account cannot be deactivated or deleted");
        }
        return user;
    }
}
