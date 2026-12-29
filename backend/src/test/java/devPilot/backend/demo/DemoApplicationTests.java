package devPilot.backend.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import com.sun.net.httpserver.HttpServer;
import com.openai.models.ErrorObject;
import com.openai.core.http.Headers;
import com.openai.errors.UnexpectedStatusCodeException;
import devPilot.backend.ai.AiModels;
import devPilot.backend.ai.GeminiLimits;
import devPilot.backend.entity.*;
import devPilot.backend.exceptions.BudgetExceededException;
import devPilot.backend.exceptions.DeactivatedException;
import devPilot.backend.exceptions.EmailTakenException;
import devPilot.backend.github.GithubClient;
import devPilot.backend.rag.ChunkStore;
import devPilot.backend.rag.CodeChunk;
import devPilot.backend.repository.*;
import devPilot.backend.security.AppUserPrinciple;
import devPilot.backend.security.RateLimiter;
import devPilot.backend.services.AnswerCache;
import devPilot.backend.services.BudgetService;
import devPilot.backend.services.UserService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import reactor.core.publisher.Flux;

/** Runs the app against a temporary Postgres (Docker must be running). GitHub and OpenAI are replaced. */
@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(properties = {
        "spring.config.import=",
        "app.encryption-key=test-key-that-is-at-least-32-characters",
        "app.admin.github-id=1",
        "app.mail.script-url=",
        "app.mail.api-key=test-mail-key",
        "app.mail.to=owner@example.com",
        "app.mail.from=DevPilot <hello@example.com>",
        "app.demo.repo=Octocat/Demo",
        "app.demo.questions-per-day=4",
        "app.chat.max-chats=3",
        "app.chat.max-kept=1",
        "app.budget.monthly-limit-usd=1.00"})
class DemoApplicationTests {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    private static final BlockingQueue<String> EMAILS = new LinkedBlockingQueue<>();

    /** Stands in for Resend. */
    @DynamicPropertySource
    static void mail(DynamicPropertyRegistry registry) throws java.io.IOException {
        HttpServer server = HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            EMAILS.add(exchange.getRequestHeaders().getFirst("Authorization") + " "
                    + new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        registry.add("app.mail.api-url", () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/");
    }

    @MockitoBean GithubClient github;
    @MockitoBean AiModels ai;
    private final ChatModel chatModel = mock(ChatModel.class);
    private final EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
    private final ChatModel geminiChat = mock(ChatModel.class);
    private final EmbeddingModel geminiEmbedding = mock(EmbeddingModel.class);
    private final ChatModel geminiBackupChat = mock(ChatModel.class);

    @Autowired MockMvc mvc;
    @Autowired UserService users;
    @Autowired UserRepository userRepository;
    @Autowired CodeRepoRepository repos;
    @Autowired ConversationRepository conversations;
    @Autowired ChatMessageRepository messages;
    @Autowired ChunkStore chunkStore;
    @Autowired BudgetService budget;
    @Autowired JdbcTemplate jdbc;
    @Autowired GeminiLimits limits;
    @Autowired RateLimiter limiter;
    @Autowired AnswerCache answers;
    @Autowired devPilot.backend.services.ChatRetention retention;

    private User alice;
    private User bob;

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE users, code_repos, code_chunks, conversations, chat_messages, openai_spending, "
                + "ai_usage, demo_usage, repo_overviews, answer_cache, help_messages, password_resets, pending_signups, spring_session CASCADE");
        EMAILS.clear();
        limiter.reset();
        alice = users.upsertFromGithub(Map.of("id", 1, "login", "alice"), "alice-token", "read:user");
        bob = users.upsertFromGithub(Map.of("id", 2, "login", "bob"), "bob-token", "read:user");
        limits.reset();
        answers.reset();
        when(ai.configured(AiProvider.OPENAI)).thenReturn(true);
        when(ai.chat(AiProvider.OPENAI)).thenReturn(chatModel);
        when(ai.embedding(AiProvider.OPENAI)).thenReturn(embeddingModel);
        when(ai.chat(AiProvider.GEMINI)).thenReturn(geminiChat);
        when(ai.embedding(AiProvider.GEMINI)).thenReturn(geminiEmbedding);
        when(ai.geminiBackupChat()).thenReturn(geminiBackupChat);
        when(geminiBackupChat.stream(any(Prompt.class))).thenReturn(Flux.error(dailyLimit()));
        embeds(embeddingModel);
        embeds(geminiEmbedding);
    }

    private static void embeds(EmbeddingModel model) {
        when(model.embedForResponse(anyList())).thenAnswer(call -> {
            List<String> texts = call.getArgument(0);
            return new EmbeddingResponse(IntStream.range(0, texts.size())
                    .mapToObj(i -> new Embedding(vector(texts.get(i).contains("login") ? 0 : 1), i)).toList());
        });
    }

    @Test
    void storesGithubTokensEncryptedAndUpdatesTheSameUser() {
        User again = users.upsertFromGithub(Map.of("id", 1, "login", "alice2"), "new-token", "read:user");
        assertThat(again.getId()).isEqualTo(alice.getId());
        assertThat(userRepository.count()).isEqualTo(2);
        User stored = userRepository.findById(alice.getId()).orElseThrow();
        assertThat(stored.getAccessToken()).doesNotContain("new-token");
        assertThat(users.decryptAccessToken(stored)).isEqualTo("new-token");
    }

    @Test
    void signsUpAndLogsInWithAPassword() throws Exception {
        Cookie session = session(signUp(
                "{'name':' Fay ','email':' Fay@Example.com ','password':'correct horse'}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.provider").value("EMAIL"))
                .andExpect(jsonPath("$.displayName").value("Fay")).andExpect(jsonPath("$.admin").value(false)));
        mvc.perform(get("/api/auth/me").cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.userName").value("fay@example.com"));
        mvc.perform(get("/api/admin/users").cookie(session)).andExpect(status().isForbidden());
        // Kept in the database, so a restart of the server does not log anyone out.
        assertThat(session.isHttpOnly()).isTrue();
        assertThat(session.getAttribute("SameSite")).isEqualToIgnoringCase("lax");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM spring_session", Long.class)).isEqualTo(1);
        String hash = userRepository.findByEmail("fay@example.com").orElseThrow().getPasswordHash();
        assertThat(hash).startsWith("$2").doesNotContain("horse");

        // The same address in other letters is the same account.
        password("signup", "{'name':'X','email':'FAY@example.com','password':'another one'}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(containsString("already exists")));
        password("login", "{'email':'fay@EXAMPLE.com','password':'correct horse'}").andExpect(status().isOk());
        for (String wrong : List.of("{'email':'fay@example.com','password':'wrong'}",
                "{'email':'nobody@example.com','password':'wrong'}", "{'email':'bob','password':'bob-token'}")) {
            password("login", wrong).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("The email address or password is wrong."));
        }
        for (String bad : List.of("{'name':'','email':'g@example.com','password':'long enough'}",
                "{'name':'G','email':'not-an-email','password':'long enough'}",
                "{'name':'G','email':'g@example.com','password':'short'}",
                "{'name':'G','email':'g@example.com','password':'Password123'}",
                "{'name':'G','email':'g@example.com','password':'g@example.com'}",
                "{'name':'G','email':'g@example.com','password':'" + "\u0939".repeat(30) + "'}",
                "{'name':'G','email':'g@example.com'}", "{}")) {
            password("signup", bad).andExpect(status().isBadRequest());
        }
        assertThat(userRepository.count()).isEqualTo(3);
    }

    @Test
    void githubGetsTheAddressToComeBackTo() throws Exception {
        assertThat(mvc.perform(get("/oauth2/authorization/github")).andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl())
                .contains("redirect_uri=http://localhost/login/oauth2/code/github");
    }

    @Test
    void googleAndPasswordAccountsNeverShareAnAddress() throws Exception {
        signUp("{'name':'Hal','email':'hal@example.com','password':'correct horse'}").andExpect(status().isCreated());
        assertThatThrownBy(() -> users.upsertFromGoogle(Map.of("sub", "g-5", "email", "Hal@example.com")))
                .isInstanceOf(EmailTakenException.class);
        users.upsertFromGoogle(Map.of("sub", "g-6", "email", "Ida@example.com"));
        password("signup", "{'name':'Ida','email':'ida@example.com','password':'correct horse'}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(containsString("Google")));
    }

    @Test
    void stopsPasswordGuessing() throws Exception {
        signUp("{'name':'Jo','email':'jo@example.com','password':'correct horse'}");
        for (int i = 0; i < 5; i++) {
            password("login", "{'email':'jo@example.com','password':'guess'}").andExpect(status().isBadRequest());
        }
        password("login", "{'email':'jo@example.com','password':'correct horse'}")
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void aDeactivatedUserCannotLogInWithTheirPassword() throws Exception {
        signUp("{'name':'Kim','email':'kim@example.com','password':'correct horse'}");
        User kim = userRepository.findByEmail("kim@example.com").orElseThrow();
        mvc.perform(post("/api/admin/users/" + kim.getId() + "/deactivate").with(as(alice)));
        password("login", "{'email':'kim@example.com','password':'correct horse'}").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("account_deactivated"));
        password("login", "{'email':'kim@example.com','password':'wrong'}").andExpect(status().isBadRequest());
        // After a delete, the same address can sign up again.
        mvc.perform(delete("/api/admin/users/" + kim.getId()).with(as(alice))).andExpect(status().isNoContent());
        signUp("{'name':'Kim','email':'kim@example.com','password':'correct horse'}").andExpect(status().isCreated());
    }

    @Test
    void resetsAForgottenPassword() throws Exception {
        Cookie before = session(signUp(
                "{'name':'Lee','email':'lee@example.com','password':'correct horse'}"));
        EMAILS.clear();
        password("forgot", "{'email':'nobody@example.com'}").andExpect(status().isNoContent());
        password("forgot", "{'email':'Lee@example.com'}").andExpect(status().isNoContent());
        String email = EMAILS.poll(10, TimeUnit.SECONDS);
        assertThat(email).contains("\"to\":[\"lee@example.com\"]");
        assertThat(EMAILS).isEmpty();
        var link = java.util.regex.Pattern.compile("/reset-password#([\\w-]{43})").matcher(email);
        assertThat(link.find()).isTrue();
        String token = link.group(1);
        assertThat(jdbc.queryForObject("SELECT token_hash FROM password_resets", String.class)).isNotEqualTo(token);

        // A refused password does not use up the link.
        password("reset", "{'token':'" + token + "','password':'lee@example.com'}").andExpect(status().isBadRequest());
        Thread.sleep(5);
        password("reset", "{'token':'" + token + "','password':'a new password'}").andExpect(status().isNoContent());
        password("reset", "{'token':'" + token + "','password':'a third password'}").andExpect(status().isBadRequest());
        mvc.perform(get("/api/auth/me").cookie(before)).andExpect(status().isUnauthorized());
        password("login", "{'email':'lee@example.com','password':'correct horse'}").andExpect(status().isBadRequest());
        Cookie after = session(password("login", "{'email':'lee@example.com','password':'a new password'}"));
        mvc.perform(get("/api/auth/me").cookie(after)).andExpect(status().isOk());
    }

    @Test
    void onlyTheAdminMakesResetLinks() throws Exception {
        signUp("{'name':'Mia','email':'mia@example.com','password':'correct horse'}");
        String mia = "/api/admin/users/" + userRepository.findByEmail("mia@example.com").orElseThrow().getId();
        mvc.perform(post(mia + "/reset-link").with(as(bob))).andExpect(status().isForbidden());
        mvc.perform(post(mia + "/reset-link").with(as(alice))).andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(containsString("/reset-password#")));
        mvc.perform(post("/api/admin/users/" + bob.getId() + "/reset-link").with(as(alice)))
                .andExpect(status().isBadRequest());
        jdbc.update("UPDATE password_resets SET expires_at = now() - interval '1 second'");
        password("reset", "{'token':'x','password':'a new password'}").andExpect(status().isBadRequest());
    }

    @Test
    void makesAnAccountOnlyWithTheCodeFromTheEmail() throws Exception {
        String ned = "{'name':'Ned','email':'ned@example.com','password':'correct horse'}";
        String[] first = pending(ned);
        // Somebody else tries the same address. Neither sign up changes the other one.
        String[] second = pending("{'name':'Not Ned','email':'ned@example.com','password':'another horse'}");
        assertThat(userRepository.findByEmail("ned@example.com")).isEmpty();
        password("login", "{'email':'ned@example.com','password':'correct horse'}").andExpect(status().isBadRequest());
        assertThat(jdbc.queryForList("SELECT code_hash FROM pending_signups", String.class)).doesNotContain(first[1]);

        String wrong = first[1].equals("000000") ? "000001" : "000000";
        verify(first[0], wrong).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("wrong")));
        verify(first[0], first[1]).andExpect(status().isCreated()).andExpect(jsonPath("$.displayName").value("Ned"));
        verify(first[0], first[1]).andExpect(status().isBadRequest());
        verify(second[0], second[1]).andExpect(status().isBadRequest());
        assertThat(userRepository.count()).isEqualTo(3);
        password("signup", ned).andExpect(status().isConflict());
    }

    @Test
    void aCodeEndsAfterFiveWrongTriesOrFifteenMinutes() throws Exception {
        String[] guessed = pending("{'name':'Oz','email':'oz@example.com','password':'correct horse'}");
        String wrong = guessed[1].equals("000000") ? "000001" : "000000";
        for (int i = 0; i < 5; i++) {
            verify(guessed[0], wrong).andExpect(status().isBadRequest());
        }
        verify(guessed[0], guessed[1]).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("any more")));
        String[] late = pending("{'name':'Oz','email':'oz@example.com','password':'correct horse'}");
        jdbc.update("UPDATE pending_signups SET expires_at = now() - interval '1 second'");
        verify(late[0], late[1]).andExpect(status().isBadRequest());
        verify("not-an-id", "123456").andExpect(status().isBadRequest());
        assertThat(userRepository.count()).isEqualTo(2);
    }

    /** Signs up and enters the code from the email. */
    private ResultActions signUp(String json) throws Exception {
        String[] pending = pending(json);
        return verify(pending[0], pending[1]);
    }

    /** The id of the sign up, and the code from the email. */
    private String[] pending(String json) throws Exception {
        EMAILS.clear();
        String id = com.jayway.jsonpath.JsonPath.read(password("signup", json).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString(), "$.pendingId");
        var code = java.util.regex.Pattern.compile("(\\d{6}) is your DevPilot code")
                .matcher(EMAILS.poll(10, TimeUnit.SECONDS));
        assertThat(code.find()).isTrue();
        return new String[]{id, code.group(1)};
    }

    private ResultActions verify(String id, String code) throws Exception {
        return password("verify", "{'id':'" + id + "','code':'" + code + "'}");
    }

    /** Single quotes in the JSON are only for reading it more easily here. */
    private ResultActions password(String action, String json) throws Exception {
        return mvc.perform(post("/api/auth/password/" + action).contentType(MediaType.APPLICATION_JSON)
                .content(json.replace('\'', '"')));
    }

    private static Cookie session(ResultActions login) {
        return login.andReturn().getResponse().getCookie("DEVPILOT_SESSION");
    }

    @Test
    void neverMakesTwoAccountsForOnePerson() {
        Map<String, Object> google = Map.of("sub", "g-9", "email", "dina@example.com");
        assertThat(users.upsertFromGoogle(google).isNewAccount()).isTrue();
        assertThat(users.upsertFromGoogle(google).isNewAccount()).isFalse();
        // A changed email address is still the same Google account.
        users.upsertFromGoogle(Map.of("sub", "g-9", "email", "dina.new@example.com"));
        assertThat(userRepository.count()).isEqualTo(3);

        // Many first logins at once: some may be refused by the database, but only one account is made.
        Map<String, Object> github = Map.of("id", 500, "login", "erin");
        AtomicInteger created = new AtomicInteger();
        IntStream.range(0, 20).parallel().forEach(i -> {
            try {
                if (users.upsertFromGithub(github, "token", "read:user").isNewAccount()) {
                    created.incrementAndGet();
                }
            } catch (org.springframework.dao.DataIntegrityViolationException expected) {
                // LoginUserService tries again and then finds the account.
            }
        });
        assertThat(created).hasValue(1);
        assertThat(userRepository.count()).isEqualTo(4);
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(get("/api/repos")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/login-url")).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").with(as(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userName").value("alice"))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    void addsIndexesAndDeletesARepo() throws Exception {
        givenGithubRepo();
        mvc.perform(addRepo()).andExpect(status().isAccepted());
        CodeRepo repo = waitUntilFinished();

        assertThat(repo.getStatus()).isEqualTo(RepoStatus.READY);
        assertThat(repo.getFileCount()).isEqualTo(2);
        assertThat(repo.getIndexedChunks()).isEqualTo(2);
        assertThat(chunkStore.search(repo.getId(), vector(0), 1))
                .extracting(CodeChunk::path).containsExactly("src/Login.java");
        mvc.perform(get("/api/repos/" + repo.getId() + "/files").with(as(alice)))
                .andExpect(jsonPath("$[*].path").value(org.hamcrest.Matchers.contains("README.md", "src/Login.java")))
                .andExpect(jsonPath("$[1].lines").value(2));
        mvc.perform(addRepo()).andExpect(status().isConflict());

        mvc.perform(delete("/api/repos/" + repo.getId()).with(as(alice))).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM code_chunks", Long.class)).isZero();
    }

    @Test
    void reportsIndexingFailuresAndAllowsARetry() throws Exception {
        givenGithubRepo();
        when(embeddingModel.embedForResponse(anyList())).thenThrow(new IllegalStateException("secret detail"));
        mvc.perform(addRepo()).andExpect(status().isAccepted());
        CodeRepo repo = waitUntilFinished();
        assertThat(repo.getStatus()).isEqualTo(RepoStatus.FAILED);
        assertThat(repo.getErrorMessage()).contains("OpenAI").doesNotContain("secret detail");
        assertThat(budget.usage().spentUsd()).isZero();

        mvc.perform(post("/api/repos/" + repo.getId() + "/reindex").with(as(alice)))
                .andExpect(status().isAccepted());
        assertThat(waitUntilFinished().getStatus()).isEqualTo(RepoStatus.FAILED);
    }

    @Test
    void keepsUsersApart() throws Exception {
        CodeRepo repo = readyRepo(alice);
        Conversation conversation = conversations.save(Conversation.builder()
                .userId(alice.getId()).repoId(repo.getId()).title("Private").build());

        mvc.perform(get("/api/repos").with(as(bob))).andExpect(jsonPath("$").isEmpty());
        for (String path : List.of("/api/repos/" + repo.getId(), "/api/repos/" + repo.getId() + "/conversations",
                "/api/repos/" + repo.getId() + "/files",
                "/api/conversations/" + conversation.getId() + "/messages")) {
            mvc.perform(get(path).with(as(alice))).andExpect(status().isOk());
            mvc.perform(get(path).with(as(bob))).andExpect(status().isNotFound());
        }
        mvc.perform(delete("/api/repos/" + repo.getId()).with(as(bob))).andExpect(status().isNotFound());
        mvc.perform(delete("/api/conversations/" + conversation.getId()).with(as(bob)))
                .andExpect(status().isNotFound());
        mvc.perform(ask(repo, bob, null)).andExpect(status().isNotFound());

        CodeRepo bobsRepo = readyRepo(bob);
        mvc.perform(ask(bobsRepo, bob, conversation.getId())).andExpect(status().isNotFound());
    }

    @Test
    void streamsAndSavesAnAnswerWithItsSources() throws Exception {
        CodeRepo repo = readyRepo(alice);
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(reply("In "), reply("Login.java")));

        MvcResult result = mvc.perform(ask(repo, alice, null)).andExpect(request().asyncStarted()).andReturn();
        result.getAsyncResult(10_000);
        mvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("event:done")))
                .andExpect(content().string(containsString("blob/abc/src/Login.java#L1-L2")))
                .andExpect(content().string(containsString("\"code\":\"class Login {}\"")));

        Conversation saved = conversations.findAll().getFirst();
        assertThat(messages.findByConversationIdOrderByCreatedAt(saved.getId()))
                .extracting(ChatMessage::getContent).containsExactly("Where is login?", "In Login.java");
        assertThat(budget.usage().spentUsd()).isPositive();
    }

    @Test
    void usesGeminiFirstAndMovesNewChatsToOpenAi() throws Exception {
        when(ai.configured(AiProvider.GEMINI)).thenReturn(true);
        givenGithubRepo();
        when(geminiChat.stream(any(Prompt.class))).thenReturn(Flux.just(reply("""
                {"summary": "It logs people in.", "parts": [{"id": "a", "name": "Login"}, {"id": "b", "name": "Page"}]}""")));
        mvc.perform(addRepo()).andExpect(status().isAccepted());
        CodeRepo repo = waitUntilFinished();
        assertThat(repo.getStatus()).isEqualTo(RepoStatus.READY);
        assertThat(repo.getEmbeddingProvider()).isEqualTo(AiProvider.GEMINI);
        // The overview is written by itself once the repo is ready.
        for (int i = 0; i < 100 && savedOverviews() == 0; i++) {
            Thread.sleep(50);
        }
        assertThat(savedOverviews()).isEqualTo(1);

        when(geminiChat.stream(any(Prompt.class)))
                .thenReturn(Flux.just(reply("Free answer")), Flux.error(dailyLimit()));
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(reply("Paid answer")));
        assertThat(answerTo(ask(repo, alice, null))).contains("Free answer");
        assertThat(budget.usage().spentUsd()).isZero();

        UUID chat = conversations.findAll().getFirst().getId();
        assertThat(answerTo(ask(repo, alice, chat)))
                .contains("This chat has reached its limit", "\"startNewChat\":true").doesNotContain("Paid answer");
        // A question that was answered before needs no AI, so it still works.
        assertThat(answerTo(ask(repo, alice, null))).contains("Free answer");
        assertThat(budget.usage().spentUsd()).isZero();
        assertThat(answerTo(ask(repo, alice, null, "Who calls it?", null))).contains("Paid answer");
        assertThat(budget.usage().spentUsd()).isPositive();
    }

    @Test
    void saysSoWhenGeminiIsUsedUpAndThereIsNoOpenAiKey() throws Exception {
        when(ai.configured(AiProvider.GEMINI)).thenReturn(true);
        when(ai.configured(AiProvider.OPENAI)).thenReturn(false);
        when(geminiChat.stream(any(Prompt.class))).thenReturn(Flux.error(dailyLimit()));
        CodeRepo repo = readyRepo(alice);
        for (int i = 0; i < 2; i++) {
            assertThat(answerTo(ask(repo, alice, null)))
                    .contains("free Gemini limit is used up", "\"startNewChat\":false");
        }
        org.mockito.Mockito.verifyNoInteractions(chatModel);
    }

    @Test
    void theBackupModelContinuesTheSameChat() throws Exception {
        when(ai.configured(AiProvider.GEMINI)).thenReturn(true);
        when(geminiChat.stream(any(Prompt.class))).thenReturn(Flux.error(dailyLimit()));
        when(geminiBackupChat.stream(any(Prompt.class))).thenReturn(Flux.just(reply("Backup answer")));
        CodeRepo repo = readyRepo(alice);
        assertThat(answerTo(ask(repo, alice, null))).contains("Backup answer");
        UUID chat = conversations.findAll().getFirst().getId();
        assertThat(answerTo(ask(repo, alice, chat))).contains("Backup answer");
        org.mockito.Mockito.verify(geminiChat).stream(any(Prompt.class));
        org.mockito.Mockito.verifyNoInteractions(chatModel);
    }

    @Test
    void eachUserAddsOneNewRepoADay() throws Exception {
        givenGithubRepo();
        mvc.perform(addRepo(bob, "demo")).andExpect(status().isAccepted());
        assertThat(waitUntilFinished().getStatus()).isEqualTo(RepoStatus.READY);
        mvc.perform(delete("/api/repos/" + repos.findAll().getFirst().getId()).with(as(bob)))
                .andExpect(status().isNoContent());
        mvc.perform(addRepo(bob, "demo")).andExpect(status().isTooManyRequests())
                .andExpect(content().string(containsString("one new repo a day. Try again in 24 hours")));
        assertThat(repos.count()).isZero();

        jdbc.update("UPDATE users SET last_repo_added_at = last_repo_added_at - interval '1 day' WHERE github_id = 2");
        mvc.perform(addRepo(bob, "demo")).andExpect(status().isAccepted());
        waitUntilFinished();
    }

    @Test
    void aRepoThatCannotBeUsedDoesNotCount() throws Exception {
        givenGithubRepo();
        when(github.download("octocat", "demo", "abc")).thenReturn(new GithubClient.Download(List.of(), false));
        mvc.perform(addRepo(bob, "demo")).andExpect(status().isAccepted());
        assertThat(waitUntilFinished().getErrorMessage()).contains("No code");
        mvc.perform(delete("/api/repos/" + repos.findAll().getFirst().getId()).with(as(bob)));
        mvc.perform(addRepo(bob, "demo")).andExpect(status().isAccepted());
        waitUntilFinished();
    }

    @Test
    void readsUnchangedCodeOnlyOnce() throws Exception {
        givenGithubRepo();
        mvc.perform(addRepo()).andExpect(status().isAccepted());
        CodeRepo repo = waitUntilFinished();
        mvc.perform(addRepo(bob, "demo")).andExpect(status().isAccepted());
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (repos.findByUserIdOrderByCreatedAtDesc(bob.getId()).getFirst().getStatus() != RepoStatus.READY) {
            assertThat(System.nanoTime()).isLessThan(deadline);
            Thread.sleep(50);
        }
        org.mockito.Mockito.verify(embeddingModel, org.mockito.Mockito.times(1)).embedForResponse(anyList());
        CodeRepo copy = repos.findByUserIdOrderByCreatedAtDesc(bob.getId()).getFirst();
        assertThat(chunkStore.search(copy.getId(), vector(0), 1))
                .extracting(CodeChunk::path).containsExactly("src/Login.java");

        repos.delete(copy);
        when(github.download("octocat", "demo", "abc")).thenReturn(new GithubClient.Download(List.of(
                new GithubClient.SourceFile("README.md", "Hello, changed"),
                new GithubClient.SourceFile("src/Login.java", "class Login {}\n// login")), false));
        mvc.perform(post("/api/repos/" + repo.getId() + "/reindex").with(as(alice))).andExpect(status().isAccepted());
        assertThat(waitUntilFinished().getStatus()).isEqualTo(RepoStatus.READY);
        org.mockito.Mockito.verify(embeddingModel).embedForResponse(List.of("File: README.md\nHello, changed"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM code_chunks", Long.class)).isEqualTo(2);
    }

    @Test
    void indexesWithOpenAiAndSearchesByWordsWhenGeminiEmbeddingsRunOut() throws Exception {
        when(ai.configured(AiProvider.GEMINI)).thenReturn(true);
        when(geminiEmbedding.embedForResponse(anyList())).thenThrow(dailyLimit());
        givenGithubRepo();
        mvc.perform(addRepo()).andExpect(status().isAccepted());
        CodeRepo repo = waitUntilFinished();
        assertThat(repo.getStatus()).isEqualTo(RepoStatus.READY);
        assertThat(repo.getEmbeddingProvider()).isEqualTo(AiProvider.OPENAI);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM code_chunks", Long.class)).isEqualTo(2);

        repo.setEmbeddingProvider(AiProvider.GEMINI);
        repos.save(repo);
        when(geminiChat.stream(any(Prompt.class))).thenReturn(Flux.just(reply("Found it")));
        assertThat(answerTo(ask(repo, alice, null))).contains("Found it");
        assertThat(chunkStore.searchWords(repo.getId(), "Where is login? it's & (odd)", 1))
                .extracting(CodeChunk::path).containsExactly("src/Login.java");
    }

    @Test
    void stopsAtTheMonthlyLimit() throws Exception {
        CodeRepo repo = readyRepo(alice);
        budget.reserve(1_000_000_000L);
        MvcResult result = mvc.perform(ask(repo, alice, null)).andExpect(request().asyncStarted()).andReturn();
        result.getAsyncResult(10_000);
        mvc.perform(asyncDispatch(result)).andExpect(content().string(containsString("Monthly limit reached")));
        org.mockito.Mockito.verifyNoInteractions(chatModel);
    }

    @Test
    void parallelRequestsCannotPassTheLimitTogether() {
        AtomicInteger accepted = new AtomicInteger();
        IntStream.range(0, 40).parallel().forEach(i -> {
            try {
                budget.reserve(100_000_000L);
                accepted.incrementAndGet();
            } catch (BudgetExceededException ignored) {
                // Expected once the limit is reached.
            }
        });
        assertThat(accepted).hasValue(10);
        assertThatThrownBy(() -> budget.reserve(1)).isInstanceOf(BudgetExceededException.class);
    }

    @Test
    void settlesTheRealCost() {
        BudgetService.Reservation reservation = budget.reserve(500_000_000L);
        budget.settle(reservation, budget.chatCost(1_000_000, 100_000));
        assertThat(budget.usage().spentUsd()).isEqualByComparingTo("0.21"); // 0.15 + 0.06
    }

    @Test
    void onlyTheOneAdminReachesTheAdminPages() throws Exception {
        for (User user : List.of(bob, users.upsertFromGoogle(Map.of("sub", "1", "email", "eve@example.com")))) {
            mvc.perform(get("/api/admin/users").with(as(user))).andExpect(status().isForbidden());
            mvc.perform(get("/api/admin/help").with(as(user))).andExpect(status().isForbidden());
            mvc.perform(get("/api/admin/usage").with(as(user))).andExpect(status().isForbidden());
            mvc.perform(delete("/api/admin/users/" + alice.getId()).with(as(user))).andExpect(status().isForbidden());
            mvc.perform(post("/api/admin/users/" + user.getId() + "/activate").with(as(user)))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/api/auth/me").with(as(user))).andExpect(jsonPath("$.admin").value(false));
        }
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/usage").with(as(alice))).andExpect(jsonPath("$.limitUsd").value(1.0));
        mvc.perform(get("/api/auth/me").with(as(alice))).andExpect(jsonPath("$.admin").value(true));

        // Somebody who takes the admin's old username is still not the admin.
        User copycat = users.upsertFromGithub(Map.of("id", 99, "login", "alice"), "token", "read:user");
        mvc.perform(get("/api/admin/users").with(as(copycat))).andExpect(status().isForbidden());

        mvc.perform(post("/api/admin/users/" + alice.getId() + "/deactivate").with(as(alice)))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/api/admin/users/" + alice.getId()).with(as(alice))).andExpect(status().isBadRequest());
        assertThat(userRepository.count()).isEqualTo(4);
    }

    @Test
    void showsUsageForEachUser() throws Exception {
        CodeRepo repo = readyRepo(bob);
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(reply("In Login.java")));
        answerTo(ask(repo, bob, null));
        mvc.perform(get("/api/admin/users").with(as(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.userName=='bob')].repos").value(1))
                .andExpect(jsonPath("$[?(@.userName=='bob')].providerId").value("2"))
                .andExpect(jsonPath("$[?(@.userName=='bob')].questions").value(1))
                .andExpect(jsonPath("$[?(@.userName=='bob' && @.openAiTokens > 0 && @.openAiUsd > 0)]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.userName=='alice')].questions").value(0))
                .andExpect(jsonPath("$[?(@.userName=='alice')].admin").value(true))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("accessToken"))));
    }

    @Test
    void aDeactivatedUserIsStoppedAtOnceAndCannotLogIn() throws Exception {
        mvc.perform(post("/api/admin/users/" + bob.getId() + "/deactivate").with(as(alice)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/repos").with(as(bob)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("account_deactivated"));
        mvc.perform(get("/api/user-count").with(as(alice))).andExpect(jsonPath("$.users").value(1));
        mvc.perform(get("/api/user-count")).andExpect(status().isUnauthorized());
        assertThatThrownBy(() -> users.upsertFromGithub(Map.of("id", 2, "login", "bob"), "token", "read:user"))
                .isInstanceOf(DeactivatedException.class);

        mvc.perform(post("/api/admin/users/" + bob.getId() + "/activate").with(as(alice)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/repos").with(as(bob))).andExpect(status().isOk());
        mvc.perform(get("/api/user-count").with(as(bob))).andExpect(jsonPath("$.users").value(2));
    }

    @Test
    void aDeletedUserLosesEverythingAndCanSignUpAgain() throws Exception {
        CodeRepo bobs = readyRepo(bob);
        CodeRepo kept = readyRepo(alice);
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(reply("In Login.java")));
        answerTo(ask(bobs, bob, null));
        answerTo(ask(kept, alice, null, "Who calls it?", null));
        mvc.perform(help(bob, "Hello")).andExpect(status().isNoContent());

        mvc.perform(delete("/api/admin/users/" + bob.getId()).with(as(alice))).andExpect(status().isNoContent());
        mvc.perform(get("/api/repos").with(as(bob))).andExpect(status().isUnauthorized());
        for (String table : List.of("users", "code_repos", "code_chunks", "conversations", "ai_usage")) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class)).as(table).isEqualTo(1);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM chat_messages", Long.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM help_messages", Long.class)).isZero();

        User again = users.upsertFromGithub(Map.of("id", 2, "login", "bob"), "token", "read:user");
        assertThat(again.getId()).isNotEqualTo(bob.getId());
        mvc.perform(get("/api/repos").with(as(again))).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void googleUsersCanAddReposWithoutAGithubToken() throws Exception {
        Map<String, Object> profile = Map.of("sub", "g-1", "email", "carol@example.com", "name", "Carol");
        User carol = users.upsertFromGoogle(profile);
        assertThat(users.upsertFromGoogle(profile).getId()).isEqualTo(carol.getId());
        givenGithubRepo();
        mvc.perform(post("/api/repos").with(as(carol)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\":\"https://github.com/octocat/demo\"}")).andExpect(status().isAccepted());
        org.mockito.Mockito.verify(github).getRepo(any(), org.mockito.ArgumentMatchers.isNull());
        assertThat(waitUntilFinished().getStatus()).isEqualTo(RepoStatus.READY);
        mvc.perform(get("/api/auth/me").with(as(carol)))
                .andExpect(jsonPath("$.provider").value("GOOGLE"))
                .andExpect(jsonPath("$.userName").value("carol@example.com"));
    }

    @Test
    void helpMessagesAreSavedEmailedAndLimited() throws Exception {
        EMAILS.clear();
        mvc.perform(help(bob, "It \\\"broke\\\"")).andExpect(status().isNoContent());
        assertThat(EMAILS.poll(10, TimeUnit.SECONDS)).startsWith("Bearer test-mail-key ")
                .contains("owner@example.com", "\"reply_to\":\"bob@example.com\"", "broke");
        mvc.perform(help(bob, " ")).andExpect(status().isBadRequest());
        for (int i = 0; i < 4; i++) {
            mvc.perform(help(bob, "More")).andExpect(status().isNoContent());
        }
        mvc.perform(help(bob, "Too many")).andExpect(status().isTooManyRequests());

        mvc.perform(get("/api/admin/help").with(as(alice))).andExpect(jsonPath("$.length()").value(5));
        UUID id = jdbc.queryForObject("SELECT id FROM help_messages LIMIT 1", UUID.class);
        mvc.perform(post("/api/admin/help/" + id + "/resolve").with(as(alice))).andExpect(status().isNoContent());
        mvc.perform(get("/api/admin/help").with(as(alice))).andExpect(jsonPath("$[4].resolved").value(true));
    }

    @Test
    void anyoneCanAskAboutTheDemoRepoAFewTimes() throws Exception {
        mvc.perform(get("/api/demo")).andExpect(status().isNotFound());
        when(ai.configured(AiProvider.GEMINI)).thenReturn(true);
        when(geminiChat.stream(any(Prompt.class))).thenAnswer(call -> Flux.just(reply("In Login.java")));
        readyRepo(bob); // Only the admin's copy is shown.
        mvc.perform(get("/api/demo")).andExpect(status().isNotFound());
        readyRepo(alice);
        mvc.perform(get("/api/demo")).andExpect(status().isOk()).andExpect(jsonPath("$.repo.name").value("demo"))
                .andExpect(jsonPath("$.questions.length()").value(3)).andExpect(jsonPath("$.remaining").value(3));
        mvc.perform(get("/api/demo/files")).andExpect(jsonPath("$[0].path").value("src/Login.java"));

        for (int i = 0; i < 3; i++) {
            assertThat(answerTo(askDemo("Where is login?", "198.51.100.7"))).contains("event:done", "In Login.java");
        }
        mvc.perform(askDemo("Where is login?", "198.51.100.7")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(containsString("3 free questions")));
        assertThat(answerTo(askDemo("Where is login?", "198.51.100.8"))).contains("In Login.java");
        mvc.perform(askDemo("Where is login?", "198.51.100.8")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(containsString("all its questions")));

        assertThat(jdbc.queryForList("SELECT visitor FROM demo_usage", String.class))
                .hasSize(3).noneMatch(visitor -> visitor.contains("198.51"));
        assertThat(messages.count()).isZero();
        org.mockito.Mockito.verifyNoInteractions(chatModel, embeddingModel); // Neither of the paid models.
        mvc.perform(askDemo("x".repeat(501), "198.51.100.9")).andExpect(status().isBadRequest());
    }

    @Test
    void readyMadeDemoQuestionsAreAnsweredOnce() throws Exception {
        when(ai.configured(AiProvider.GEMINI)).thenReturn(true);
        when(geminiChat.stream(any(Prompt.class))).thenAnswer(call -> Flux.just(reply("It greets people")));
        CodeRepo repo = readyRepo(alice);
        for (int i = 0; i < 6; i++) {
            assertThat(answerTo(askDemo("What does this project do?", "198.51.100.7")))
                    .contains("event:sources", "It greets people");
        }
        org.mockito.Mockito.verify(geminiChat).stream(any(Prompt.class));
        mvc.perform(get("/api/demo")).andExpect(jsonPath("$.remaining").value(3));

        // New code gets a new answer.
        repo.setCommitSha("def");
        repos.save(repo);
        answerTo(askDemo("What does this project do?", "198.51.100.7"));
        org.mockito.Mockito.verify(geminiChat, org.mockito.Mockito.times(2)).stream(any(Prompt.class));
    }

    @Test
    void aFailedDemoAnswerDoesNotCount() throws Exception {
        when(ai.configured(AiProvider.GEMINI)).thenReturn(true);
        when(geminiChat.stream(any(Prompt.class))).thenReturn(Flux.error(new IllegalStateException("secret")));
        readyRepo(alice);
        for (int i = 0; i < 5; i++) {
            assertThat(answerTo(askDemo("Where is login?", "198.51.100.7")))
                    .contains("event:error").doesNotContain("secret");
        }
        assertThat(jdbc.queryForObject("SELECT sum(used) FROM demo_usage", Long.class)).isZero();
    }

    @Test
    void aSharedChatShowsOnlyWhatWasThereWhenItWasShared() throws Exception {
        CodeRepo repo = readyRepo(bob);
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(reply("First answer")));
        answerTo(ask(repo, bob, null));
        UUID chat = conversations.findAll().getFirst().getId();
        String share = "/api/conversations/" + chat + "/share";
        mvc.perform(post(share)).andExpect(status().isUnauthorized());
        mvc.perform(post(share).with(as(alice))).andExpect(status().isNotFound());
        String token = shareToken(mvc.perform(post(share).with(as(bob))).andExpect(status().isOk()));
        assertThat(token).hasSize(24);

        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(reply("Later answer")));
        answerTo(ask(repo, bob, chat));
        mvc.perform(get("/api/shared/" + token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.messages[1].content").value("First answer"))
                .andExpect(jsonPath("$.owner").value("octocat"))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("bob"))));
        mvc.perform(get("/api/repos/" + repo.getId() + "/conversations").with(as(bob)))
                .andExpect(jsonPath("$[0].shareToken").value(token));
        assertThat(shareToken(mvc.perform(post(share).with(as(bob))))).isEqualTo(token);
        mvc.perform(get("/api/shared/" + token)).andExpect(jsonPath("$.messages.length()").value(4));

        mvc.perform(post("/api/admin/users/" + bob.getId() + "/deactivate").with(as(alice)));
        mvc.perform(get("/api/shared/" + token)).andExpect(status().isNotFound());
        mvc.perform(post("/api/admin/users/" + bob.getId() + "/activate").with(as(alice)));
        mvc.perform(delete(share).with(as(alice))).andExpect(status().isNotFound());
        mvc.perform(delete(share).with(as(bob))).andExpect(status().isNoContent());
        mvc.perform(get("/api/shared/" + token)).andExpect(status().isNotFound());
        assertThat(shareToken(mvc.perform(post(share).with(as(bob))))).isNotEqualTo(token);
        mvc.perform(get("/api/shared/null")).andExpect(status().isNotFound());
    }

    @Test
    void writesOneOverviewForEachVersionOfARepo() throws Exception {
        CodeRepo repo = readyRepo(alice);
        String overview = "/api/repos/" + repo.getId() + "/overview";
        mvc.perform(post(overview).with(as(bob))).andExpect(status().isNotFound());
        mvc.perform(post(overview).with(as(alice))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(containsString("Gemini key")));

        when(ai.configured(AiProvider.GEMINI)).thenReturn(true);
        when(geminiChat.stream(any(Prompt.class))).thenReturn(Flux.just(reply("Sorry, no JSON")), Flux.just(reply("""
                ```json
                {"summary": "It logs people in.",
                 "start": [{"path": "/src/Login.java", "text": "The login"}, {"path": "src/Missing.java", "text": "x"}],
                 "folders": [{"path": "src/", "text": "All code"}],
                 "parts": [{"id": "a", "name": "Login", "path": "src/Login.java", "text": "Checks people"},
                           {"id": "b", "name": "Database", "path": null, "text": "Keeps people"},
                           {"id": "b", "name": "Again", "path": null, "text": "Same id"}],
                 "links": [{"from": "a", "to": "b", "text": "reads"}, {"from": "a", "to": "c", "text": "nothing"}]}
                ```""")));
        mvc.perform(post(overview).with(as(alice))).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value("It logs people in."))
                .andExpect(jsonPath("$.start.length()").value(1)).andExpect(jsonPath("$.start[0].file").value(true))
                .andExpect(jsonPath("$.folders[0].path").value("src"))
                .andExpect(jsonPath("$.parts.length()").value(2)).andExpect(jsonPath("$.links.length()").value(1));
        // Somebody else with the same version, and the demo, use the saved one.
        CodeRepo copy = readyRepo(bob);
        mvc.perform(post("/api/repos/" + copy.getId() + "/overview").with(as(bob))).andExpect(status().isOk());
        mvc.perform(get("/api/demo/overview")).andExpect(jsonPath("$.parts[0].name").value("Login"));
        org.mockito.Mockito.verify(geminiChat, org.mockito.Mockito.times(2)).stream(any(Prompt.class));
        org.mockito.Mockito.verifyNoInteractions(chatModel);
    }

    @Test
    void aDeepAnswerOpensMoreFiles() throws Exception {
        CodeRepo repo = readyRepo(alice);
        chunkStore.save(repo.getId(), List.of(new CodeChunk("src/Session.java", 1, 9, "class Session { secretWord }")),
                List.of(vector(1)));
        jdbc.update("DELETE FROM code_chunks WHERE path = 'src/Login.java'");
        chunkStore.save(repo.getId(), java.util.stream.IntStream.range(0, 6).mapToObj(i ->
                new CodeChunk("src/Login.java", i * 10 + 1, i * 10 + 10, "part " + i)).toList(),
                java.util.Collections.nCopies(6, vector(0)));
        List<String> prompts = new java.util.concurrent.CopyOnWriteArrayList<>();
        List<String> replies = List.of("OPEN src/Session.java\nOPEN ../../etc/passwd", "OPEN Session.java", "The answer");
        when(chatModel.stream(any(Prompt.class))).thenAnswer(call -> {
            prompts.add(((Prompt) call.getArgument(0)).getContents());
            return Flux.just(reply(replies.get(prompts.size() - 1)));
        });
        String events = answerTo(ask(repo, alice, null, "Where is login?", true));
        assertThat(events).contains("event:step", "Opened src/Session.java", "The answer").doesNotContain("passwd");
        assertThat(prompts).hasSize(3); // The second reply asked for nothing new.
        assertThat(prompts.get(0)).doesNotContain("secretWord");
        assertThat(prompts.get(2)).contains("secretWord");
        assertThat(messages.findAll()).anyMatch(m -> m.getSources() != null && m.getSources().contains("Session.java"));
        assertThat(jdbc.queryForObject("SELECT questions FROM ai_usage", Long.class)).isEqualTo(1);
    }

    @Test
    void saysWhichFilesToChangeForAnIssue() throws Exception {
        CodeRepo repo = readyRepo(alice);
        when(github.getIssue(any(), org.mockito.ArgumentMatchers.eq(12L), any()))
                .thenReturn(new GithubClient.Issue(12, "Login is slow", "It takes a minute"));
        List<String> prompts = new java.util.concurrent.CopyOnWriteArrayList<>();
        when(chatModel.stream(any(Prompt.class))).thenAnswer(call -> {
            prompts.add(((Prompt) call.getArgument(0)).getContents());
            return Flux.just(reply(prompts.size() == 1 ? "DONE" : "Change Login.java"));
        });
        String link = "https://github.com/Octocat/demo/issues/12";
        assertThat(answerTo(ask(repo, alice, null, link, false))).contains("Change Login.java", "Issue #12: Login is slow");
        assertThat(prompts.get(1)).contains("It takes a minute");
        assertThat(messages.findAll()).anyMatch(m -> m.getContent().startsWith("Which files do I need to change")
                && !m.getContent().contains("It takes a minute"));
        mvc.perform(ask(repo, alice, null, "https://github.com/other/repo/issues/1", false))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(containsString("another repo")));
        assertThat(conversations.count()).isEqualTo(1);
    }

    @Test
    void theAiLooksForMoreCodeOnlyWhenItNeedsIt() throws Exception {
        CodeRepo repo = readyRepo(alice);
        chunkStore.save(repo.getId(), List.of(new CodeChunk("src/Session.java", 1, 9, "class Session { secretWord }")),
                List.of(vector(1)));
        jdbc.update("DELETE FROM code_chunks WHERE path = 'src/Login.java'");
        chunkStore.save(repo.getId(), IntStream.range(0, 6).mapToObj(i ->
                new CodeChunk("src/Login.java", i * 10 + 1, i * 10 + 10, "part " + i)).toList(),
                java.util.Collections.nCopies(6, vector(0)));
        List<String> prompts = new java.util.concurrent.CopyOnWriteArrayList<>();
        List<List<String>> replies = List.of(List.of("I need more code.\nOP", "EN src/Session.java"),
                List.of("SEARCH where login ends"), List.of("OPEN src/Session.java"), List.of("It is ", "here"),
                List.of("About 2 weeks. ".repeat(40), "This is an estimate."));
        when(chatModel.stream(any(Prompt.class))).thenAnswer(call -> {
            prompts.add(((Prompt) call.getArgument(0)).getContents());
            return Flux.fromIterable(replies.get(prompts.size() - 1).stream().map(DemoApplicationTests::reply).toList());
        });
        String events = answerTo(ask(repo, alice, null));
        assertThat(events).contains("Opened src/Session.java", "Searched for where login ends", "It is here")
                .doesNotContain("I need more code", "OPEN src");
        // The third reply asked for nothing new, so the fourth request had to be answered.
        assertThat(prompts).hasSize(4);
        assertThat(prompts.get(0)).contains("OPEN path/of/a/file", "Size: 2 files").doesNotContain("secretWord");
        assertThat(prompts.get(1)).contains("secretWord", "OPEN path/of/a/file");
        assertThat(prompts.get(3)).contains("Answer now with what you have").doesNotContain("OPEN path/of/a/file");
        assertThat(jdbc.queryForObject("SELECT questions FROM ai_usage", Long.class)).isEqualTo(1);

        // Advice and estimates take one request, and the text is not lost while it is held back.
        events = answerTo(ask(repo, alice, null, "How long would it take to build this with AI?", null));
        assertThat(events).contains("About 2 weeks. ".repeat(40), "This is an estimate.");
        assertThat(prompts).hasSize(5);
        assertThat(prompts.get(4)).contains("do not refuse");
    }

    @Test
    void theSameFirstQuestionIsAnsweredOnlyOnce() throws Exception {
        CodeRepo repo = readyRepo(alice);
        CodeRepo copy = readyRepo(bob);
        AtomicInteger calls = new AtomicInteger();
        when(chatModel.stream(any(Prompt.class))).thenAnswer(call -> Flux.just(reply("Answer " + calls.incrementAndGet())));
        assertThat(answerTo(ask(repo, alice, null))).contains("Answer 1", "\"saved\":false");
        UUID first = conversations.findAll().getFirst().getId();
        assertThat(answerTo(ask(copy, bob, null, "  where is   LOGIN", null))).contains("Answer 1", "\"saved\":true",
                "\"code\":\"class Login {}\"");
        answers.reset(); // As after a restart of the server.
        assertThat(answerTo(ask(copy, bob, null))).contains("Answer 1", "\"code\":\"class Login {}\"");
        assertThat(calls).hasValue(1);
        assertThat(messages.count()).isEqualTo(6);
        assertThat(jdbc.queryForList("SELECT question || sources FROM answer_cache", String.class))
                .hasSize(1).noneMatch(row -> row.toLowerCase().contains("where") || row.contains("class Login"));

        // Follow-ups, deep answers and new code are answered again.
        assertThat(answerTo(ask(repo, alice, first))).contains("Answer 2");
        assertThat(answerTo(ask(copy, bob, null, "Where is login?", true))).doesNotContain("Answer 1");
        repo.setCommitSha("def");
        repos.save(repo);
        assertThat(answerTo(ask(repo, alice, null))).doesNotContain("Answer 1", "\"saved\":true");
    }

    @Test
    void writesTheLastAnswerAgain() throws Exception {
        CodeRepo repo = readyRepo(alice);
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(reply("Old")), Flux.just(reply("New")),
                Flux.error(new IllegalStateException("secret")));
        answerTo(ask(repo, alice, null));
        UUID chat = conversations.findAll().getFirst().getId();
        assertThat(answerTo(again(repo, alice, chat))).contains("New");
        assertThat(answerTo(again(repo, alice, chat))).contains("event:error"); // The answer stays.
        assertThat(messages.findByConversationIdOrderByCreatedAt(chat)).extracting(ChatMessage::getContent)
                .containsExactly("Where is login?", "New");
        mvc.perform(get("/api/conversations/" + chat + "/messages").with(as(alice)))
                .andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[1].content").value("New"))
                .andExpect(jsonPath("$[1].sources[0].code").value("class Login {}"));
        // The next person gets the new answer.
        assertThat(answerTo(ask(readyRepo(bob), bob, null))).contains("New", "\"saved\":true");
        mvc.perform(again(repo, bob, chat)).andExpect(status().isNotFound());
        mvc.perform(again(repo, alice, null)).andExpect(status().isBadRequest());
    }

    @Test
    void chatsAreDeletedAfterThirtyDaysUnlessTheyAreKept() throws Exception {
        CodeRepo repo = readyRepo(alice);
        when(chatModel.stream(any(Prompt.class))).thenAnswer(call -> Flux.just(reply("Here")));
        String list = "/api/repos/" + repo.getId() + "/conversations";
        for (String question : List.of("one", "two", "three")) {
            answerTo(ask(repo, alice, null, question, null));
        }
        UUID one = chat("one");
        String keep = "/api/conversations/" + one + "/keep";
        mvc.perform(post(keep).with(as(bob))).andExpect(status().isNotFound());
        mvc.perform(post(keep)).andExpect(status().isUnauthorized());
        for (int i = 0; i < 2; i++) {
            mvc.perform(post(keep).with(as(alice))).andExpect(status().isNoContent());
        }
        mvc.perform(post("/api/conversations/" + chat("two") + "/keep").with(as(alice))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("You can keep 1 chat")));
        mvc.perform(get(list).with(as(alice))).andExpect(jsonPath("$[2].kept").value(true))
                .andExpect(jsonPath("$[2].expiresAt").isEmpty()).andExpect(jsonPath("$[0].expiresAt").isNotEmpty());
        mvc.perform(get("/api/conversations/limits").with(as(alice))).andExpect(jsonPath("$.chats").value(3))
                .andExpect(jsonPath("$.maxChats").value(3)).andExpect(jsonPath("$.kept").value(1))
                .andExpect(jsonPath("$.next").value("two"));

        // There is no room for a fourth one, so the oldest that is not kept makes room.
        answerTo(ask(repo, alice, null, "four", null));
        assertThat(titles()).containsExactlyInAnyOrder("one", "three", "four");
        assertThat(messages.count()).isEqualTo(6);

        // A new question starts the time again.
        jdbc.update("UPDATE conversations SET expires_at = now() + interval '1 hour'");
        answerTo(ask(repo, alice, chat("four"), "more", null));
        jdbc.update("UPDATE conversations SET expires_at = expires_at - interval '2 hours'");
        jdbc.update("INSERT INTO answer_cache (github_repo_id, commit_sha, question, content, sources, created_at) "
                + "VALUES (1, 'x', 'x', '', '[]', now() - interval '8 days')");
        ReflectionTestUtils.invokeMethod(retention, "clean");
        assertThat(titles()).containsExactlyInAnyOrder("one", "four");
        assertThat(messages.count()).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM answer_cache WHERE commit_sha = 'x'", Long.class)).isZero();

        mvc.perform(delete(keep).with(as(alice))).andExpect(status().isNoContent());
        mvc.perform(get(list).with(as(alice))).andExpect(jsonPath("$[1].expiresAt").isNotEmpty());
        ReflectionTestUtils.invokeMethod(retention, "clean");
        assertThat(titles()).contains("one");

        // Chats from before the time limit get the full time.
        jdbc.update("UPDATE conversations SET expires_at = NULL");
        ReflectionTestUtils.invokeMethod(retention, "start");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM conversations WHERE expires_at > now() + interval '29 days'",
                Long.class)).isEqualTo(2);
    }

    private List<String> titles() {
        return conversations.findAll().stream().map(Conversation::getTitle).toList();
    }

    private UUID chat(String title) {
        return conversations.findAll().stream().filter(chat -> chat.getTitle().equals(title)).findFirst().orElseThrow()
                .getId();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder again(
            CodeRepo repo, User user, UUID chat) throws Exception {
        return post("/api/repos/" + repo.getId() + "/ask").cookie(session(mvc.perform(get("/api/auth/me").with(as(user)))))
                .contentType(MediaType.APPLICATION_JSON).content("{\"again\":true,\"question\":\"x\",\"conversationId\":"
                        + (chat == null ? "null" : "\"" + chat + "\"") + "}");
    }

    private long savedOverviews() {
        return jdbc.queryForObject("SELECT count(*) FROM repo_overviews", Long.class);
    }

    private static String shareToken(ResultActions result) throws Exception {
        return com.jayway.jsonpath.JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.token");
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder askDemo(
            String question, String address) {
        return post("/api/demo/ask").with(request -> {
            request.setRemoteAddr(address);
            return request;
        }).contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"" + question + "\"}");
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder help(
            User user, String message) {
        return post("/api/help").with(as(user)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"bob@example.com\",\"message\":\"" + message + "\"}");
    }

    private String answerTo(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder ask)
            throws Exception {
        MvcResult result = mvc.perform(ask).andExpect(request().asyncStarted()).andReturn();
        result.getAsyncResult(10_000);
        return mvc.perform(asyncDispatch(result)).andReturn().getResponse().getContentAsString();
    }

    private static RuntimeException dailyLimit() {
        return UnexpectedStatusCodeException.builder().statusCode(429).headers(Headers.builder().build())
                .error(ErrorObject.builder().message("GenerateRequestsPerDayPerProjectPerModel-FreeTier").code("429").param("").type("").build())
                .build();
    }

    private void givenGithubRepo() {
        when(github.getRepo(any(), any()))
                .thenReturn(new GithubClient.RepoInfo(7, "octocat", "demo", null, "Java", 3, "main"));
        when(github.latestCommit(any(), any())).thenReturn("abc");
        when(github.download("octocat", "demo", "abc")).thenReturn(new GithubClient.Download(List.of(
                new GithubClient.SourceFile("README.md", "Hello"),
                new GithubClient.SourceFile("src/Login.java", "class Login {}\n// login")), false));
    }

    private CodeRepo readyRepo(User owner) {
        CodeRepo repo = repos.save(CodeRepo.builder().userId(owner.getId()).githubRepoId(7L).owner("octocat")
                .name("demo").commitSha("abc").status(RepoStatus.READY).build());
        chunkStore.save(repo.getId(), List.of(new CodeChunk("src/Login.java", 1, 2, "class Login {}")),
                List.of(vector(0)));
        return repo;
    }

    private CodeRepo waitUntilFinished() throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (System.nanoTime() < deadline) {
            CodeRepo repo = repos.findAll().getFirst();
            if (!repo.getStatus().isRunning()) {
                return repo;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Indexing did not finish");
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder addRepo() {
        return addRepo(alice, "demo");
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder addRepo(User user, String name) {
        return post("/api/repos").with(as(user)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\":\"https://github.com/octocat/" + name + "\"}");
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder ask(
            CodeRepo repo, User user, UUID conversationId) throws Exception {
        return ask(repo, user, conversationId, "Where is login?", null);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder ask(
            CodeRepo repo, User user, UUID conversationId, String question, Boolean deep) throws Exception {
        // Logged in before asking, as in a browser.
        Cookie login = session(mvc.perform(get("/api/auth/me").with(as(user))));
        String id = conversationId == null ? "null" : "\"" + conversationId + "\"";
        return post("/api/repos/" + repo.getId() + "/ask").cookie(login).contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversationId\":" + id + ",\"question\":\"" + question + "\""
                        + (deep == null ? "" : ",\"deep\":" + deep) + "}");
    }

    private static RequestPostProcessor as(User user) {
        return oauth2Login().oauth2User(new AppUserPrinciple(user, Map.of("id", 1)));
    }

    private static ChatResponse reply(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    private static float[] vector(int direction) {
        float[] values = new float[ChunkStore.DIMENSIONS];
        values[direction] = 1;
        return values;
    }

    @Test
    void swaggerDescribesTheApiButOpensNothing() throws Exception {
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        String docs = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("DevPilot API"))
                .andExpect(jsonPath("$.paths['/api/repos/{repoId}/ask'].post.summary").exists())
                // Who is logged in comes from the session, so it is not something to fill in.
                .andExpect(jsonPath("$.paths['/api/repos'].get.parameters").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertThat(docs).doesNotContain("AppUserPrinciple", "passwordHash");
        mvc.perform(get("/api/repos")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
    }
}
