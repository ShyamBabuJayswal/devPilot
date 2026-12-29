package devPilot.backend.github;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import devPilot.backend.config.AppProperties;
import devPilot.backend.exceptions.ApiException;
import devPilot.backend.exceptions.BadRequestException;
import devPilot.backend.exceptions.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class GithubClient {
    private static final long MB = 1024L * 1024;

    private final AppProperties properties;
    private final JsonMapper json;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public record RepoInfo(long id, String owner, String name, String description, String language,
                           int stars, String defaultBranch) {
    }

    /** The body is null when the issue has only a title. */
    public record Issue(long number, String title, String body) {
    }

    public record SourceFile(String path, String content) {
    }

    public record Download(List<SourceFile> files, boolean truncated) {
    }

    /** Looks up a repo and rejects it unless it is public. */
    public RepoInfo getRepo(RepoUrl url, String token) {
        JsonNode repo = get("/repos/" + url.owner() + "/" + url.name(), token);
        if (repo.path("private").asBoolean(true)) {
            throw new BadRequestException("Only public repos are supported");
        }
        return new RepoInfo(
                repo.path("id").asLong(),
                repo.path("owner").path("login").asString(),
                repo.path("name").asString(),
                text(repo, "description"),
                text(repo, "language"),
                repo.path("stargazers_count").asInt(),
                repo.path("default_branch").asString());
    }

    public String latestCommit(RepoInfo repo, String token) {
        JsonNode commits = get("/repos/" + repo.owner() + "/" + repo.name() + "/commits?per_page=1", token);
        String sha = commits.path(0).path("sha").asString("");
        if (!sha.matches("[0-9a-f]{40,64}")) {
            throw new BadRequestException("This repo has no commits yet");
        }
        return sha;
    }

    public Issue getIssue(RepoUrl repo, long number, String token) {
        JsonNode issue;
        try {
            issue = get("/repos/" + repo.owner() + "/" + repo.name() + "/issues/" + number, token);
        } catch (NotFoundException ex) {
            throw new NotFoundException("Issue #" + number + " was not found in this repo");
        }
        if (issue.has("pull_request")) {
            throw new BadRequestException("This link is a pull request. Use a link to an issue.");
        }
        return new Issue(number, issue.path("title").asString(""), text(issue, "body"));
    }

    /** Reads the useful text files of one commit. Nothing from the archive is written to disk by name. */
    public Download download(String owner, String name, String sha) {
        AppProperties.Indexing limits = properties.indexing();
        Path archive = null;
        try {
            archive = Files.createTempFile("devpilot-", ".zip");
            // The repo is public, so the user's token is not sent here.
            HttpRequest request = HttpRequest.newBuilder(URI.create(
                            properties.github().downloadUrl() + "/" + owner + "/" + name + "/zip/" + sha))
                    .timeout(Duration.ofMinutes(3))
                    .header("User-Agent", "devpilot")
                    .build();
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    throw new ApiException(HttpStatus.BAD_GATEWAY, "GitHub could not provide this repo's code");
                }
                copy(body, archive, limits.maxDownloadMb() * MB);
            }
            return read(archive, limits);
        } catch (IOException ex) {
            throw unreachable(ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unreachable(ex);
        } finally {
            deleteQuietly(archive);
        }
    }

    private static void copy(InputStream body, Path target, long maxBytes) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        try (OutputStream out = Files.newOutputStream(target)) {
            for (int n; (n = body.read(buffer)) != -1; ) {
                total += n;
                if (total > maxBytes) {
                    throw new BadRequestException("This repo is too large (over " + maxBytes / MB + " MB)");
                }
                out.write(buffer, 0, n);
            }
        }
    }

    private static Download read(Path archive, AppProperties.Indexing limits) throws IOException {
        int maxBytes = limits.maxFileKb() * 1024;
        // Skipped entries still have to be unpacked, so this also stops a zip bomb.
        long remaining = limits.maxDownloadMb() * MB * 10;
        List<SourceFile> files = new ArrayList<>();
        boolean truncated = false;
        byte[] skip = new byte[64 * 1024];
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                // GitHub puts everything inside one top folder named after the repo and commit.
                String path = entry.getName().substring(entry.getName().indexOf('/') + 1);
                byte[] content = null;
                if (!entry.isDirectory() && FileFilter.accepts(path)) {
                    content = zip.readNBytes(maxBytes + 1);
                    remaining -= content.length;
                }
                for (int n; (n = zip.read(skip)) != -1; ) {
                    remaining -= n;
                    if (remaining < 0) {
                        throw new BadRequestException("This repo is too large to index");
                    }
                }
                if (content == null || FileFilter.looksBinary(content)
                        || FileFilter.looksLikeData(path, content.length)) {
                    continue;
                }
                if (content.length > maxBytes) {
                    truncated = true;
                    continue;
                }
                if (files.size() == limits.maxFiles()) {
                    return new Download(files, true);
                }
                files.add(new SourceFile(path, new String(content, StandardCharsets.UTF_8)));
            }
        }
        return new Download(files, truncated);
    }

    private JsonNode get(String path, String token) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(properties.github().apiUrl() + path))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "devpilot");
        if (token != null) { // Google users have none. GitHub then allows fewer requests per hour.
            builder.header("Authorization", "Bearer " + token);
        }
        HttpRequest request = builder.build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            return switch (response.statusCode()) {
                case 200 -> json.readTree(response.body());
                case 401 -> throw new ApiException(HttpStatus.UNAUTHORIZED,
                        "Your GitHub login has expired. Please log in again.");
                case 403, 429 -> throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                        "GitHub is limiting requests. Please try again later.");
                case 404 -> throw new NotFoundException("Repo not found. Check the link, and that the repo is public.");
                case 409 -> throw new BadRequestException("This repo is empty");
                default -> throw new ApiException(HttpStatus.BAD_GATEWAY, "GitHub is not responding properly");
            };
        } catch (IOException ex) {
            throw unreachable(ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unreachable(ex);
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isString() ? value.asString() : null;
    }

    private static ApiException unreachable(Exception cause) {
        return new ApiException(HttpStatus.BAD_GATEWAY, "Could not reach GitHub. Please try again.", cause);
    }

    private static void deleteQuietly(Path file) {
        try {
            if (file != null) {
                Files.deleteIfExists(file);
            }
        } catch (IOException ignored) {
            // The operating system cleans its temp folder.
        }
    }
}
