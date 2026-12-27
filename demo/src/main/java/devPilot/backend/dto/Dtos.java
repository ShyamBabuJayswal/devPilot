package devPilot.backend.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import devPilot.backend.entity.ChatMessage;
import devPilot.backend.entity.CodeRepo;
import devPilot.backend.entity.Conversation;
import devPilot.backend.entity.RepoStatus;
import devPilot.backend.entity.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** What the API receives and returns. */
public final class Dtos {
    /** Something, an @, and a domain with a dot. */
    private static final String EMAIL = "[^\\s@]+@[^\\s@]+\\.[^\\s@.]{2,}";

    private Dtos() {
    }

    /** passwordReset is false when emails cannot reach users yet. */
    public record LoginInfo(LoginOption github, LoginOption google, boolean passwordReset) {
    }

    public record SignUpRequest(
            @NotBlank(message = "Enter your name")
            @Size(max = 100, message = "Names can have at most 100 characters") String name,
            @NotBlank(message = "Enter your email address")
            @Email(regexp = EMAIL, message = "Enter a valid email address")
            @Size(max = 100, message = "This email address is too long") String email,
            @NotNull(message = "Enter a password")
            @Size(max = 200, message = "This password is too long") String password) {
        /** Phones often add a space after an email address. */
        public SignUpRequest {
            email = email == null ? null : email.strip();
        }
    }

    /** The email address still has to be verified. */
    public record PendingSignUp(UUID pendingId) {
    }

    public record VerifyRequest(
            @NotNull(message = "Sign up again to get a new code") UUID id,
            @NotBlank(message = "Enter the code from the email") @Size(max = 20) String code) {
    }

    public record LoginRequest(
            @NotBlank(message = "Enter your email address") @Size(max = 200) String email,
            @NotBlank(message = "Enter your password") @Size(max = 200) String password) {
    }

    public record ForgotRequest(
            @NotBlank(message = "Enter your email address")
            @Email(message = "Enter a valid email address") @Size(max = 200) String email) {
        public ForgotRequest {
            email = email == null ? null : email.strip();
        }
    }

    public record ResetRequest(
            @NotBlank(message = "This link is not valid. Ask for a new one.") @Size(max = 200) String token,
            @NotNull(message = "Enter a password")
            @Size(max = 200, message = "This password is too long") String password) {
    }

    public record ResetLink(String url) {
    }

    /** The url is relative to this backend. */
    public record LoginOption(String url, boolean configured) {
    }

    public record UserCount(long users) {
    }

    public record HelpRequest(
            @NotBlank(message = "Enter your email address")
            @Email(message = "Enter a valid email address")
            @Size(max = 200) String email,
            @NotBlank(message = "Write your question or problem")
            @Size(max = 4000, message = "Messages can have at most 4,000 characters") String message) {
    }

    public record UserView(UUID id, String userName, String displayName, String avatarUrl, String provider,
                           boolean admin) {
        public static UserView of(User user, boolean admin) {
            return new UserView(user.getId(), user.getUserName(), user.getDisplayName(), user.getAvatarUrl(),
                    user.provider(), admin);
        }
    }

    public record AddRepoRequest(@NotBlank(message = "Enter a GitHub repo link") @Size(max = 300) String url) {
    }

    public record RepoView(UUID id, String owner, String name, String description, String language, int stars,
                           String commitSha, RepoStatus status, String errorMessage, int fileCount,
                           int totalChunks, int indexedChunks, boolean truncated, Instant createdAt) {
        public static RepoView of(CodeRepo r) {
            return new RepoView(r.getId(), r.getOwner(), r.getName(), r.getDescription(), r.getLanguage(),
                    r.getStars(), r.getCommitSha(), r.getStatus(), r.getErrorMessage(), r.getFileCount(),
                    r.getTotalChunks(), r.getIndexedChunks(), r.isTruncated(), r.getCreatedAt());
        }
    }

    public record ConversationView(UUID id, String title, Instant updatedAt) {
        public static ConversationView of(Conversation c) {
            return new ConversationView(c.getId(), c.getTitle(), c.getUpdatedAt());
        }
    }

    /** An indexed file and how many lines it has. */
    public record FileView(String path, int lines) {
    }

    /** A part of a file that was used for an answer. Code holds its first lines, or null in older answers. */
    public record Source(String path, int startLine, int endLine, String url, String code) {
    }

    public record MessageView(UUID id, ChatMessage.Role role, String content, List<Source> sources,
                              Instant createdAt) {
    }

    public record AskRequest(
            UUID conversationId,
            @NotBlank(message = "Enter a question")
            @Size(max = 4000, message = "Questions can have at most 4,000 characters") String question) {
    }
}
