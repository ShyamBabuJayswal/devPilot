package devPilot.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import com.sun.net.httpserver.HttpServer;
import devPilot.backend.config.AppProperties;
import devPilot.backend.entity.AiProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.prompt.Prompt;

/** Sends real requests to a small local server that answers like Gemini. */
class GeminiTests {
    private static final String LIMIT = """
            [{"error":{"code":429,"message":"You exceeded your current quota. Please retry in 0.2s.",
            "status":"RESOURCE_EXHAUSTED","details":[{"quotaId":"GenerateRequests%sPerProjectPerModel-FreeTier"}]}}]""";

    private HttpServer server;
    private final AtomicInteger requests = new AtomicInteger();
    private volatile String lastBody;
    private volatile String lastPath;
    private volatile int failures;
    private volatile String failure;
    private volatile int failureStatus = 429;
    /** Only this model fails, or every model when empty. */
    private volatile String failingModel = "";

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            lastBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            lastPath = exchange.getRequestURI().getPath();
            boolean fail = requests.incrementAndGet() <= failures && lastBody.contains(failingModel);
            boolean chat = lastPath.endsWith("/chat/completions");
            String body = fail ? failure : chat ? """
                    data: {"id":"1","object":"chat.completion.chunk","created":1,"model":"m","choices":[{"index":0,"delta":{"role":"assistant","content":"Hello"}}]}

                    data: {"id":"1","object":"chat.completion.chunk","created":1,"model":"m","choices":[{"index":0,"delta":{"content":" there"},"finish_reason":"stop"}]}

                    data: [DONE]

                    """ : """
                    {"object":"list","model":"m","data":[{"object":"embedding","index":0,"embedding":[0.5,0.25]},
                    {"object":"embedding","index":1,"embedding":[1,0]}]}""";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type",
                    !fail && chat ? "text/event-stream" : "application/json");
            exchange.sendResponseHeaders(fail ? failureStatus : 200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void streamsAnAnswer() {
        assertThat(chat(limits("not-configured"))).isEqualTo("Hello there");
        assertThat(lastPath).isEqualTo("/v1beta/openai/chat/completions");
        assertThat(lastBody).contains("gemini-test", "reasoning_effort").doesNotContain("temperature", "include_obfuscation");
    }

    @Test
    void makesEmbeddingsOfTheRightSize() {
        var response = models("not-configured").embedding(AiProvider.GEMINI).embedForResponse(List.of("a", "b"));
        assertThat(response.getResults()).hasSize(2);
        assertThat(response.getResults().getFirst().getOutput()).containsExactly(0.5f, 0.25f);
        assertThat(lastBody).contains("\"dimensions\":1536", "\"encoding_format\":\"float\"");
    }

    @Test
    void theBackupModelAnswersWithoutAWaitWhenTheFirstIsAtItsLimit() {
        failures = 100;
        failingModel = "\"gemini-test\"";
        for (String limit : List.of("PerMinute", "PerDay")) {
            failure = LIMIT.formatted(limit);
            requests.set(0);
            GeminiLimits limits = limits("sk-test");
            assertThat(chat(limits)).isEqualTo("Hello there");
            assertThat(lastBody).contains("gemini-backup");
            assertThat(chat(limits)).isEqualTo("Hello there");
            assertThat(requests).hasValue(3); // The first model is not asked again.
            assertThat(limits.choose(GeminiLimits.Use.CHAT)).isEqualTo(AiProvider.GEMINI);
        }
    }

    @Test
    void theBackupModelAnswersWhenTheFirstIsOverloaded() {
        failures = 1;
        failureStatus = 503;
        failure = "[{\"error\":{\"code\":503,\"message\":\"The model is overloaded.\"}}]";
        GeminiLimits limits = limits("not-configured");
        assertThat(chat(limits)).isEqualTo("Hello there");
        assertThat(lastBody).contains("gemini-backup");
    }

    @Test
    void waitsForTheLimitPerMinute() {
        failures = 2;
        failure = LIMIT.formatted("PerMinute");
        GeminiLimits limits = limits("not-configured");
        assertThat(chat(limits)).isEqualTo("Hello there");
        assertThat(requests).hasValue(3);
        assertThat(limits.usedUp(GeminiLimits.Use.CHAT)).isFalse();
    }

    @Test
    void movesToOpenAiWhenTheDailyLimitIsReached() {
        failures = 100;
        failure = LIMIT.formatted("PerDay");
        GeminiLimits limits = limits("sk-test");
        assertThat(limits.choose(GeminiLimits.Use.CHAT)).isEqualTo(AiProvider.GEMINI);
        assertThatThrownBy(() -> chat(limits)).isInstanceOf(GeminiLimitException.class);
        assertThatThrownBy(() -> chat(limits)).isInstanceOf(GeminiLimitException.class);
        assertThat(requests).hasValue(2); // One for each model.
        assertThat(limits.choose(GeminiLimits.Use.CHAT)).isEqualTo(AiProvider.OPENAI);
        assertThat(limits.choose(GeminiLimits.Use.EMBEDDING)).isEqualTo(AiProvider.GEMINI);
    }

    @Test
    void namesTheKeyThatIsWrong() {
        failures = 1;
        failureStatus = 400;
        failure = "[{\"error\":{\"code\":400,\"message\":\"API key not valid. Please pass a valid API key.\"}}]";
        assertThatThrownBy(() -> chat(limits("not-configured"))).satisfies(error ->
                assertThat(AiErrors.toApiException(error, AiProvider.GEMINI)).hasMessageContaining("GEMINI_API_KEY"));
    }

    private String chat(GeminiLimits limits) {
        return limits.chat(1, Duration.ofSeconds(2), model ->
                model.stream(new Prompt("Hi")).toStream()
                        .map(r -> r.getResult() == null ? "" : r.getResult().getOutput().getText())
                        .filter(java.util.Objects::nonNull).collect(Collectors.joining()));
    }

    private GeminiLimits limits(String openAiKey) {
        return new GeminiLimits(models(openAiKey));
    }

    private AiModels models(String openAiKey) {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta/openai/";
        return new AiModels(null, null, new AppProperties(null, null, false, null, null, null, null, null, null,
                new AppProperties.Gemini("test-key", url, "gemini-test", "gemini-backup", "embedding-test", 100), null, null), openAiKey);
    }
}
