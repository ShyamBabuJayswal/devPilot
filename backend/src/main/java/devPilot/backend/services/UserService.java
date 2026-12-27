package devPilot.backend.services;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import devPilot.backend.config.AppProperties;
import devPilot.backend.entity.User;
import devPilot.backend.exceptions.BadRequestException;
import devPilot.backend.exceptions.DeactivatedException;
import devPilot.backend.exceptions.EmailTakenException;
import devPilot.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.encrypt.TextEncryptor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserService {
    private final UserRepository userRepository;
    private final TextEncryptor textEncryptor;
    private final AppProperties properties;

    /** Finds or creates the user of a GitHub login. */
    @Transactional
    public User upsertFromGithub(Map<String, Object> attributes, String accessToken, String scopes) {
        Object id = attributes.get("id");
        if (id == null) {
            throw new BadRequestException("GitHub profile did not contain an id");
        }
        Long githubId = toLong(id);
        String login = asText(attributes.get("login"));
        if (login == null) {
            throw new BadRequestException("GitHub profile did not contain a login");
        }
        User user = userRepository.findByGitHubID(githubId)
                .orElseGet(() -> User.builder().gitHubID(githubId).build());
        user.setAccessToken(textEncryptor.encrypt(accessToken));
        user.setTokenScopes(scopes);
        return login(user, login, asText(attributes.get("name")), asText(attributes.get("avatar_url")));
    }

    /** Finds or creates the user of a Google login. */
    @Transactional
    public User upsertFromGoogle(Map<String, Object> attributes) {
        String googleId = asText(attributes.get("sub"));
        String email = asText(attributes.get("email"));
        if (googleId == null || email == null) {
            throw new BadRequestException("Google profile did not contain an id and email");
        }
        User user = userRepository.findByGoogleId(googleId)
                .orElseGet(() -> {
                    // Not joined together: the address of a password account was never proven.
                    if (userRepository.findByEmail(email.toLowerCase(Locale.ROOT)).isPresent()) {
                        throw new EmailTakenException();
                    }
                    return User.builder().googleId(googleId).build();
                });
        return login(user, email, asText(attributes.get("name")), asText(attributes.get("picture")));
    }

    private User login(User user, String userName, String displayName, String avatarUrl) {
        if (!user.isActive()) {
            throw new DeactivatedException();
        }
        user.setUserName(shorten(userName, 100));
        user.setDisplayName(shorten(displayName == null ? userName : displayName, 100));
        user.setAvatarUrl(avatarUrl == null || avatarUrl.length() > 500 ? null : avatarUrl);
        user.setLastLoginAt(Instant.now());
        user.setNewAccount(user.getId() == null);
        return userRepository.save(user);
    }

    @Transactional(readOnly = true)
    public User requiredById(UUID id) {
        return userRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("User not found"));
    }

    /** How many people have an account that is not deactivated. */
    public long count() {
        return userRepository.countByActiveTrue();
    }

    /**
     * There is exactly one admin: the GitHub account whose permanent id is set in ADMIN_GITHUB_ID.
     * A username would not be safe, because somebody else can take it after a rename.
     */
    public boolean isAdmin(User user) {
        Long adminId = properties.admin().githubId();
        return adminId != null && adminId > 0 && adminId.equals(user.getGitHubID());
    }

    /** The user's GitHub token, or null for other users. */
    public String decryptAccessToken(User user) {
        return user.getAccessToken() == null ? null : textEncryptor.decrypt(user.getAccessToken());
    }

    private static String asText(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private static String shorten(String text, int length) {
        return text.length() <= length ? text : text.substring(0, length);
    }

    private static Long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(value));
    }
}
