package devPilot.backend.config;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app")
public record AppProperties(
        String frontendUrl,
        String proxyKey,
        boolean cookieSecure,
        String encryptionKey,
        Github github,
        Indexing indexing,
        Chat chat,
        Demo demo,
        Budget budget,
        Gemini gemini,
        Admin admin,
        Mail mail) {

    /** The permanent id of the one GitHub account that is the admin. */
    public record Admin(Long githubId) {
    }

    /** Emails go through the owner's Gmail (gmail-mailer.gs) if scriptUrl is set, else through Resend. */
    public record Mail(String scriptUrl, String scriptSecret, String apiUrl, String apiKey, String from, String to) {
    }

    public record Github(String apiUrl, String downloadUrl) {
    }

    public record Indexing(int maxDownloadMb, int maxFileKb, int maxFiles, int maxChunks) {
    }

    /** Chats are deleted keepDays after the last question. The other two limits are for each user. */
    public record Chat(int maxOutputTokens, int contextChunks, int historyMessages, int keepDays, int maxChats,
                       int maxKept) {
    }

    public record Gemini(String apiKey, String baseUrl, String chatModel, String backupChatModel,
                         String embeddingModel, int maxOutputTokens) {
    }

    /** repo is owner/name. The admin has to add it like any other repo. */
    public record Demo(String repo, int questionsPerVisitor, int questionsPerDay) {
    }

    public record Budget(
            BigDecimal monthlyLimitUsd,
            BigDecimal chatInputUsdPerMillion,
            BigDecimal chatOutputUsdPerMillion,
            BigDecimal embeddingUsdPerMillion) {
    }
}
