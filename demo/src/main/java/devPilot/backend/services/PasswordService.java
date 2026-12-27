package devPilot.backend.services;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import devPilot.backend.config.AppProperties;
import devPilot.backend.entity.User;
import devPilot.backend.exceptions.ApiException;
import devPilot.backend.exceptions.BadRequestException;
import devPilot.backend.exceptions.DeactivatedException;
import devPilot.backend.exceptions.NotFoundException;
import devPilot.backend.repository.UserRepository;
import devPilot.backend.security.RateLimiter;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.DependsOn;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Accounts with an email address and a password. Only a hash of the password is saved. */
@Service
@DependsOn("entityManagerFactory") // Hibernate creates users, which password_resets refers to.
@RequiredArgsConstructor
public class PasswordService {
    private static final int MIN_LENGTH = 8;
    /** BCrypt cannot use more than this. */
    private static final int MAX_BYTES = 72;
    private static final Set<String> TOO_COMMON = Set.of("password", "password1", "password123", "12345678",
            "123456789", "1234567890", "11111111", "00000000", "qwertyui", "qwerty123", "qwertyuiop", "iloveyou",
            "abcd1234", "admin123", "welcome1", "india123", "devpilot");

    private final UserRepository users;
    private final RateLimiter limiter;
    private final MailService mail;
    private final JdbcTemplate jdbc;
    private final AppProperties properties;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();
    /** Compared when an email address is unknown, so that the answer takes equally long. */
    private final String unusedHash = encoder.encode(UUID.randomUUID().toString());

    @PostConstruct
    void createTable() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS password_resets (
                    token_hash VARCHAR(64) PRIMARY KEY,
                    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                    expires_at TIMESTAMPTZ NOT NULL
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS pending_signups (
                    id UUID PRIMARY KEY,
                    email VARCHAR(100) NOT NULL,
                    name VARCHAR(100) NOT NULL,
                    password_hash VARCHAR(100) NOT NULL,
                    code_hash VARCHAR(64) NOT NULL,
                    tries INT NOT NULL DEFAULT 0,
                    expires_at TIMESTAMPTZ NOT NULL
                )""");
    }

    /** Either the new user, or the id of a sign up that waits for the code from the email. */
    public record SignUp(User user, UUID pendingId) {
    }

    private record Pending(String email, String name, String passwordHash, String codeHash) {
    }

    /**
     * Makes the account only after the email address is verified. Several people may be signing up with one address;
     * the one who can read its emails gets the account. Without email, the account is made at once.
     */
    public SignUp signUp(String name, String rawEmail, String password, String ip) {
        limiter.use("signup|" + ip, 10, Duration.ofHours(1));
        String email = normal(rawEmail);
        checkPassword(password, email);
        checkFree(email);
        String passwordHash = encoder.encode(password);
        if (!mail.canReachUsers()) {
            return new SignUp(create(email, name.strip(), passwordHash), null);
        }
        limiter.use("verify-email|" + email, 5, Duration.ofHours(1));
        UUID id = UUID.randomUUID();
        String code = "%06d".formatted(random.nextInt(1_000_000));
        jdbc.update("DELETE FROM pending_signups WHERE expires_at < now()");
        jdbc.update("INSERT INTO pending_signups (id, email, name, password_hash, code_hash, expires_at) "
                + "VALUES (?, ?, ?, ?, ?, now() + interval '15 minutes')",
                id, email, name.strip(), passwordHash, hash(id + code));
        boolean sent = mail.send(email, null, code + " is your DevPilot code", """
                Enter this code to create your DevPilot account. It works for 15 minutes.

                %s

                If you did not ask for this, ignore this email. No account is made without the code.
                """.formatted(code)).join();
        if (!sent) {
            jdbc.update("DELETE FROM pending_signups WHERE id = ?", id);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The email with your code could not be sent. Please try again later.");
        }
        return new SignUp(null, id);
    }

    /** Makes the account when the code is right. Five wrong codes end the sign up. */
    public User verify(UUID id, String code, String ip) {
        limiter.use("verify|" + ip, 30, Duration.ofMinutes(15));
        List<Pending> found = jdbc.query("""
                UPDATE pending_signups SET tries = tries + 1 WHERE id = ? AND tries < 5 AND expires_at > now()
                RETURNING email, name, password_hash, code_hash""",
                (row, n) -> new Pending(row.getString("email"), row.getString("name"),
                        row.getString("password_hash"), row.getString("code_hash")), id);
        if (found.isEmpty()) {
            throw new BadRequestException("This code does not work any more. Ask for a new one.");
        }
        Pending pending = found.getFirst();
        if (!pending.codeHash().equals(hash(id + code.strip()))) {
            throw new BadRequestException("This code is wrong. Check the email again.");
        }
        checkFree(pending.email());
        User user = create(pending.email(), pending.name(), pending.passwordHash());
        jdbc.update("DELETE FROM pending_signups WHERE email = ?", pending.email());
        return user;
    }

    private void checkFree(String email) {
        if (users.findByEmail(email).isPresent()) {
            throw taken("An account with this email address already exists. Log in instead.");
        }
        if (users.existsByGoogleIdIsNotNullAndUserNameIgnoreCase(email)) {
            throw taken("This email address already has an account through Google. Log in with Google.");
        }
    }

    private User create(String email, String name, String passwordHash) {
        User user = User.builder().email(email).userName(email).displayName(name).passwordHash(passwordHash)
                .passwordChangedAt(now()).lastLoginAt(Instant.now()).build();
        try {
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            // Pressed twice, or two people at the same moment. The database allows only one.
            throw taken("An account with this email address already exists. Log in instead.");
        }
    }

    public User logIn(String rawEmail, String password, String ip) {
        String email = normal(rawEmail);
        String mine = "login|" + email + "|" + ip;
        limiter.use("login-ip|" + ip, 50, Duration.ofMinutes(15));
        limiter.use("login-email|" + email, 50, Duration.ofMinutes(15));
        limiter.use(mine, 5, Duration.ofMinutes(15));
        User user = users.findByEmail(email).orElse(null);
        boolean usable = password.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
        boolean right = encoder.matches(usable ? password : "", user == null ? unusedHash : user.getPasswordHash());
        if (user == null || !right || !usable) {
            // The same words for both, so nobody can find out who has an account here.
            throw new ApiException(HttpStatus.BAD_REQUEST, "The email address or password is wrong.");
        }
        if (!user.isActive()) {
            throw new ApiException(HttpStatus.FORBIDDEN, DeactivatedException.CODE);
        }
        limiter.forget(mine);
        user.setLastLoginAt(Instant.now());
        return users.save(user);
    }

    /** Never says whether the account exists. */
    public void forgot(String rawEmail, String ip) {
        if (!mail.canReachUsers()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Password reset by email is not set up yet. Ask the DevPilot admin for a reset link.");
        }
        String email = normal(rawEmail);
        limiter.use("forgot-ip|" + ip, 10, Duration.ofHours(1));
        limiter.use("forgot|" + email, 3, Duration.ofHours(1));
        users.findByEmail(email).filter(User::isActive).ifPresent(user -> mail.send(email, null,
                "Reset your DevPilot password", """
                        Open this link to choose a new password. It works once, for one hour.

                        %s

                        If you did not ask for this, ignore this email. Your password stays the same.
                        """.formatted(createLink(user, Duration.ofHours(1)))));
    }

    /** For the admin, to help somebody who cannot receive the email. */
    public String linkFor(UUID userId) {
        User user = users.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
        if (user.getPasswordHash() == null) {
            throw new BadRequestException("This user logs in without a password");
        }
        return createLink(user, Duration.ofHours(24));
    }

    /** Uses up the link, saves the new password, and logs the user out everywhere (see AccountFilter). */
    @Transactional
    public void reset(String token, String password, String ip) {
        limiter.use("reset|" + ip, 20, Duration.ofHours(1));
        checkPassword(password, null);
        List<UUID> owner = jdbc.queryForList(
                "DELETE FROM password_resets WHERE token_hash = ? AND expires_at > now() RETURNING user_id",
                UUID.class, hash(token));
        if (owner.isEmpty()) {
            throw new BadRequestException("This link is not valid any more. Ask for a new one.");
        }
        User user = users.findById(owner.getFirst()).orElseThrow(() -> new NotFoundException("User not found"));
        if (password.strip().equalsIgnoreCase(user.getEmail())) {
            throw new BadRequestException("Your password cannot be your email address."); // Keeps the link usable.
        }
        jdbc.update("DELETE FROM password_resets WHERE user_id = ?", user.getId());
        user.setPasswordHash(encoder.encode(password));
        user.setPasswordChangedAt(now());
        users.save(user);
    }

    /** The token is after the #, so browsers do not send it to servers or other sites. */
    private String createLink(User user, Duration valid) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.update("DELETE FROM password_resets WHERE expires_at < now()");
        jdbc.update("INSERT INTO password_resets (token_hash, user_id, expires_at) "
                + "VALUES (?, ?, now() + ? * interval '1 second')", hash(token), user.getId(), valid.toSeconds());
        return properties.frontendUrl() + "/reset-password#" + token;
    }

    private static void checkPassword(String password, String email) {
        if (password.length() < MIN_LENGTH) {
            throw new BadRequestException("Use at least %d characters for your password.".formatted(MIN_LENGTH));
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new BadRequestException("This password is too long. Use at most %d characters.".formatted(MAX_BYTES));
        }
        if (password.isBlank() || TOO_COMMON.contains(password.toLowerCase(Locale.ROOT))) {
            throw new BadRequestException("This password is too easy to guess. Choose another one.");
        }
        if (password.strip().equalsIgnoreCase(email)) {
            throw new BadRequestException("Your password cannot be your email address.");
        }
    }

    private static ApiException taken(String message) {
        return new ApiException(HttpStatus.CONFLICT, message);
    }

    private static String normal(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    /** Whole milliseconds, so that a login right after it is never earlier because of rounding. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
