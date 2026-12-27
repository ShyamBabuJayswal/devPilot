package devPilot.backend.services;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import devPilot.backend.config.AppProperties;
import devPilot.backend.entity.User;
import devPilot.backend.exceptions.ApiException;
import devPilot.backend.exceptions.NotFoundException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.DependsOn;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Saves help messages for the admin page and emails them to the admin.
 */
@Service
@DependsOn("entityManagerFactory") // Hibernate creates users, which help_messages refers to.
@RequiredArgsConstructor
public class HelpService {
    private static final int MAX_PER_DAY = 5;

    private final JdbcTemplate jdbc;
    private final AppProperties properties;
    private final MailService mail;

    public record HelpMessage(UUID id, String userName, String displayName, String email, String message,
                              boolean emailed, boolean resolved, Instant createdAt) {
    }

    @PostConstruct
    void createTable() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS help_messages (
                    id UUID PRIMARY KEY,
                    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                    email VARCHAR(200) NOT NULL,
                    message TEXT NOT NULL,
                    emailed BOOLEAN NOT NULL DEFAULT false,
                    resolved BOOLEAN NOT NULL DEFAULT false,
                    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
                )""");
    }

    public void send(User user, String email, String message) {
        UUID id = UUID.randomUUID();
        // One statement, so sending many at the same moment does not easily pass the limit.
        int saved = jdbc.update("""
                INSERT INTO help_messages (id, user_id, email, message)
                SELECT ?, ?, ?, ? WHERE (SELECT count(*) FROM help_messages
                    WHERE user_id = ? AND created_at > now() - interval '1 day') < ?""",
                id, user.getId(), email, message, user.getId(), MAX_PER_DAY);
        if (saved == 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "You have sent %d messages today. Please try again tomorrow.".formatted(MAX_PER_DAY));
        }
        email(id, user, email, message);
    }

    /** The message is already saved, so a failed email only means that the admin reads it on the admin page. */
    private void email(UUID id, User user, String email, String message) {
        String to = properties.mail().to();
        if (!mail.configured() || to == null || to.isBlank()) {
            return;
        }
        mail.send(to, email, "DevPilot help: " + user.getUserName(), "From: %s (%s)%nReply to: %s%n%n%s".formatted(
                user.getDisplayName(), user.getUserName(), email, message)).thenAccept(sent -> {
                    if (sent) {
                        jdbc.update("UPDATE help_messages SET emailed = true WHERE id = ?", id);
                    }
                });
    }

    public List<HelpMessage> list() {
        return jdbc.query("""
                SELECT h.*, u.github_username, u.display_name FROM help_messages h JOIN users u ON u.id = h.user_id
                ORDER BY h.resolved, h.created_at DESC LIMIT 200""",
                (row, n) -> new HelpMessage(row.getObject("id", UUID.class), row.getString("github_username"),
                        row.getString("display_name"), row.getString("email"), row.getString("message"),
                        row.getBoolean("emailed"), row.getBoolean("resolved"),
                        row.getTimestamp("created_at").toInstant()));
    }

    public void setResolved(UUID id, boolean resolved) {
        if (jdbc.update("UPDATE help_messages SET resolved = ? WHERE id = ?", resolved, id) == 0) {
            throw new NotFoundException("Message not found");
        }
    }
}
