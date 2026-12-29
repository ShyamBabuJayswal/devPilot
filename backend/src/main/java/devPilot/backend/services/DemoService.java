package devPilot.backend.services;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import devPilot.backend.ai.AiErrors;
import devPilot.backend.ai.AiModels;
import devPilot.backend.ai.GeminiLimitException;
import devPilot.backend.ai.GeminiLimits;
import devPilot.backend.config.AppProperties;
import devPilot.backend.dto.Dtos.DemoView;
import devPilot.backend.dto.Dtos.MessageView;
import devPilot.backend.dto.Dtos.RepoView;
import devPilot.backend.dto.Dtos.Source;
import devPilot.backend.entity.AiProvider;
import devPilot.backend.entity.ChatMessage;
import devPilot.backend.entity.CodeRepo;
import devPilot.backend.exceptions.ApiException;
import devPilot.backend.exceptions.NotFoundException;
import devPilot.backend.repository.CodeRepoRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.DependsOn;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets people without an account ask about one repo. Only the free AI answers. Questions are not saved in the database,
 * except the answers to the ready-made ones, which are then free for everybody.
 */
@Service
@DependsOn("entityManagerFactory") // Hibernate creates code_repos, which demo_answers refers to.
@RequiredArgsConstructor
public class DemoService {
    public static final List<String> QUESTIONS = List.of(
            "What does this project do?",
            "How does it find the right code for a question?",
            "How is login kept safe?");
    /** How often the AI may look for more code. Each time is one more request to the free AI. */
    private static final int LOOKUPS = 1;
    private static final String EVERYONE = "everyone";

    private final CodeRepoRepository repos;
    private final RepoReader reader;
    private final RepoAgent agent;
    private final AnswerCache answers;
    private final AiModels models;
    private final GeminiLimits limits;
    private final AppProperties properties;
    private final JdbcTemplate jdbc;

    /** A question that may be asked. saved is its answer when it has been answered before. */
    public record Question(CodeRepo repo, String text, String visitor, LocalDate day, MessageView saved) {
    }

    @PostConstruct
    void createTables() {
        // Kept in the database, because a free server restarts often.
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS demo_usage (
                    day DATE NOT NULL,
                    visitor VARCHAR(64) NOT NULL,
                    used INT NOT NULL,
                    PRIMARY KEY (day, visitor)
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS demo_answers (
                    repo_id UUID NOT NULL REFERENCES code_repos(id) ON DELETE CASCADE,
                    question VARCHAR(200) NOT NULL,
                    commit_sha VARCHAR(64) NOT NULL,
                    content TEXT NOT NULL,
                    sources TEXT NOT NULL,
                    PRIMARY KEY (repo_id, question)
                )""");
    }

    public DemoView view(String address) {
        CodeRepo repo = repo();
        LocalDate day = today();
        int max = properties.demo().questionsPerVisitor();
        int used = jdbc.queryForList("SELECT used FROM demo_usage WHERE day = ? AND visitor = ?", Integer.class,
                day, visitor(address, day)).stream().findFirst().orElse(0);
        return new DemoView(RepoView.of(repo), QUESTIONS, max, Math.max(0, max - used));
    }

    public CodeRepo repo() {
        String[] name = properties.demo().repo().split("/", 2);
        if (name.length < 2 || !models.configured(AiProvider.GEMINI)) {
            throw unavailable();
        }
        return repos.findReadyByGithubUser(properties.admin().githubId(), name[0], name[1])
                .stream().findFirst().orElseThrow(DemoService::unavailable);
    }

    /** Counts the question, and refuses it when there were too many today. */
    @Transactional
    public Question prepare(String address, String text) {
        CodeRepo repo = repo();
        String question = text.strip();
        boolean readyMade = QUESTIONS.contains(question);
        if (readyMade) {
            MessageView saved = savedAnswer(repo, question);
            if (saved != null) {
                return new Question(repo, question, null, null, saved);
            }
        }
        if (limits.usedUp(GeminiLimits.Use.CHAT)) {
            throw new GeminiLimitException(null);
        }
        LocalDate day = today();
        jdbc.update("DELETE FROM demo_usage WHERE day < ?", day);
        // Ready-made questions do not count for the visitor, because they are answered only once.
        String visitor = readyMade ? null : visitor(address, day);
        if (visitor != null && !count(day, visitor, properties.demo().questionsPerVisitor())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You have used your %d free questions for today."
                    .formatted(properties.demo().questionsPerVisitor()));
        }
        if (!count(day, EVERYONE, properties.demo().questionsPerDay())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "The demo has answered all its questions for today.");
        }
        return new Question(repo, question, visitor, day, null);
    }

    public MessageView answer(Question question, AnswerListener listener) {
        if (question.saved() != null) {
            listener.onSources(question.saved().sources());
            return question.saved();
        }
        CodeRepo repo = question.repo();
        try {
            boolean readyMade = question.visitor() == null;
            AnswerCache.Answer known = readyMade ? null : answers.find(repo, question.text(), false);
            if (known != null) {
                listener.onSources(known.sources());
                return message(known.content(), known.sources());
            }
            RepoAgent.Answer answer = agent.answer(new RepoAgent.Task(repo, AiProvider.GEMINI, List.of(),
                    question.text(), question.text(), false, LOOKUPS, true), readyMade ? untilTheEnd(listener) : listener);
            if (answer.text().isBlank()) {
                throw AiErrors.toApiException(new IllegalStateException("Empty answer"), AiProvider.GEMINI);
            }
            List<Source> sources = reader.sources(repo, answer.found());
            if (readyMade) {
                save(repo, question.text(), answer.text(), sources);
            } else if (answer.complete()) {
                answers.remember(repo, question.text(), false, new AnswerCache.Answer(answer.text(), sources));
            }
            return message(answer.text(), sources);
        } catch (RuntimeException ex) {
            giveBack(question);
            throw ex;
        }
    }

    /** A ready-made answer is finished even when this visitor leaves, because it is saved for the next one. */
    private static AnswerListener untilTheEnd(AnswerListener listener) {
        return new AnswerListener() {
            @Override
            public void onStep(String text) {
                listener.onStep(text);
            }

            @Override
            public void onSources(List<Source> sources) {
                listener.onSources(sources);
            }

            @Override
            public boolean onText(String text) {
                listener.onText(text);
                return true;
            }
        };
    }

    private void save(CodeRepo repo, String question, String answer, List<Source> sources) {
        // Selecting from code_repos means that nothing is saved for a repo that has just been removed.
        jdbc.update("""
                INSERT INTO demo_answers (repo_id, question, commit_sha, content, sources)
                SELECT id, ?, ?, ?, ? FROM code_repos WHERE id = ?
                ON CONFLICT (repo_id, question) DO UPDATE SET commit_sha = excluded.commit_sha,
                    content = excluded.content, sources = excluded.sources""",
                question, repo.getCommitSha(), answer, reader.toJson(sources), repo.getId());
    }

    private MessageView savedAnswer(CodeRepo repo, String question) {
        return jdbc.query("""
                SELECT content, sources FROM demo_answers WHERE repo_id = ? AND question = ? AND commit_sha = ?""",
                (row, n) -> message(row.getString(1),
                        reader.withCode(repo.getId(), reader.fromJson(row.getString(2)))),
                repo.getId(), question, repo.getCommitSha()).stream().findFirst().orElse(null);
    }

    private static MessageView message(String content, List<Source> sources) {
        return new MessageView(UUID.randomUUID(), ChatMessage.Role.ASSISTANT, content, sources, Instant.now(), false);
    }

    /** One statement, so that two requests at once cannot both take the last question. */
    private boolean count(LocalDate day, String visitor, int max) {
        return max > 0 && jdbc.update("""
                INSERT INTO demo_usage (day, visitor, used) VALUES (?, ?, 1)
                ON CONFLICT (day, visitor) DO UPDATE SET used = demo_usage.used + 1 WHERE demo_usage.used < ?""",
                day, visitor, max) > 0;
    }

    /** A question without an answer does not count. */
    private void giveBack(Question question) {
        for (String visitor : new String[] {question.visitor(), EVERYONE}) {
            jdbc.update("UPDATE demo_usage SET used = used - 1 WHERE day = ? AND visitor = ? AND used > 0",
                    question.day(), visitor);
        }
    }

    /**
     * Recognises a visitor for one day without storing their address: nobody can turn this back into the address
     * without the key.
     */
    private String visitor(String address, LocalDate day) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(properties.encryptionKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(
                    mac.doFinal(("demo:" + day + ":" + network(address)).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** One home gets a whole range of IPv6 addresses, so only the first half counts. */
    static String network(String address) {
        if (!address.contains(":")) {
            return address;
        }
        try {
            byte[] bytes = InetAddress.getByName(address).getAddress();
            return HexFormat.of().formatHex(bytes.length == 16 ? Arrays.copyOf(bytes, 8) : bytes);
        } catch (UnknownHostException ex) {
            return address;
        }
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    private static NotFoundException unavailable() {
        return new NotFoundException("The demo is not available right now");
    }
}
