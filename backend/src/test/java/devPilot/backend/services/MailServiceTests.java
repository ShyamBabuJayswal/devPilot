package devPilot.backend.services;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import devPilot.backend.config.AppProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Sending through gmail-mailer.gs. Google answers a POST with a redirect to the result. */
class MailServiceTests {
    private final AtomicReference<String> received = new AtomicReference<>();
    private volatile String result = "{\"sent\":true}";
    private HttpServer server;
    private MailService mail;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/exec", exchange -> {
            received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.getResponseHeaders().add("Location", "/result");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/result", exchange -> {
            byte[] body = result.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(exchange.getRequestMethod().equals("GET") ? 200 : 405, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        mail = with("http://127.0.0.1:" + server.getAddress().getPort() + "/exec", "not-configured");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static MailService with(String scriptUrl, String apiKey) {
        return new MailService(new AppProperties(null, null, false, null, null, null, null, null, null, null, null,
                new AppProperties.Mail(scriptUrl, "the-secret", "http://127.0.0.1:1/", apiKey,
                        "DevPilot <onboarding@resend.dev>", "")), JsonMapper.builder().build());
    }

    @Test
    void sendsThroughGmail() {
        assertThat(mail.canReachUsers()).isTrue();
        assertThat(mail.send("a@example.com", "b@example.com", "Hi", "Text").join()).isTrue();
        assertThat(received.get()).contains("\"secret\":\"the-secret\"", "\"to\":\"a@example.com\"",
                "\"replyTo\":\"b@example.com\"", "\"subject\":\"Hi\"", "\"text\":\"Text\"");
    }

    @Test
    void noticesWhenGmailDidNotSend() {
        result = "{\"sent\":false,\"error\":\"limit\"}";
        assertThat(mail.send("a@example.com", null, "Hi", "Text").join()).isFalse();
        result = "<html>Sign in</html>";
        assertThat(mail.send("a@example.com", null, "Hi", "Text").join()).isFalse();
    }

    @Test
    void worksWithoutAnySetup() {
        assertThat(with("", "not-configured").configured()).isFalse();
        assertThat(with("", "not-configured").canReachUsers()).isFalse();
        assertThat(with("", "re_test").canReachUsers()).isFalse();
    }
}
