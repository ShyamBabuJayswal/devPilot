package devPilot.backend.services;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import devPilot.backend.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends email from the owner's Gmail (gmail-mailer.gs) or through Resend. Both are web APIs, because free hosting
 * often blocks the ports that normal email needs.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MailService {
    private final AppProperties properties;
    private final JsonMapper json;
    /** Google Apps Script answers with a redirect to the result. */
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    private boolean usesGmail() {
        String url = properties.mail().scriptUrl();
        return url != null && !url.isBlank();
    }

    public boolean configured() {
        if (usesGmail()) {
            return true;
        }
        String key = properties.mail().apiKey();
        return key != null && !key.isBlank() && !key.startsWith("not-configured");
    }

    /** Resend's own test address only reaches the owner of the Resend account, so users need MAIL_FROM. */
    public boolean canReachUsers() {
        return usesGmail() || configured() && !properties.mail().from().contains("@resend.dev");
    }

    /** Sends in the background. The result is false when it failed. */
    public CompletableFuture<Boolean> send(String to, String replyTo, String subject, String text) {
        AppProperties.Mail mail = properties.mail();
        boolean gmail = usesGmail();
        Map<String, Object> body = new HashMap<>(Map.of("subject", subject, "text", text));
        if (gmail) {
            body.putAll(Map.of("secret", mail.scriptSecret(), "to", to));
        } else {
            body.putAll(Map.of("from", mail.from(), "to", List.of(to)));
        }
        if (replyTo != null) {
            body.put(gmail ? "replyTo" : "reply_to", replyTo);
        }
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(gmail ? mail.scriptUrl() : mail.apiUrl()))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("User-Agent", "devpilot")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if (!gmail) {
            request.header("Authorization", "Bearer " + mail.apiKey());
        }
        return http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString()).handle((response, error) -> {
            if (error != null) {
                log.warn("Could not send an email: {}", error.getMessage());
                return false;
            }
            // The script answers 200 even when it fails, and Google shows a web page when it is not deployed right.
            if (response.statusCode() / 100 != 2 || gmail && !response.body().contains("\"sent\":true")) {
                String answer = response.body();
                log.warn("Could not send an email: {} {}", response.statusCode(),
                        answer.substring(0, Math.min(answer.length(), 300)));
                return false;
            }
            return true;
        });
    }
}
