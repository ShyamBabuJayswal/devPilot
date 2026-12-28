package devPilot.backend.github;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Decides which files are worth indexing. */
public final class FileFilter {
    private static final Set<String> SKIPPED_FOLDERS = Set.of(
            "node_modules", "vendor", "dist", "build", "target", "out", "bin", "obj", "coverage",
            ".git", ".idea", ".vscode", ".next", ".gradle", "__pycache__", ".venv", "venv", "third_party",
            "__snapshots__", "fixtures", "testdata", "locales");

    private static final Set<String> SKIPPED_FILES = Set.of(
            "package-lock.json", "yarn.lock", "pnpm-lock.yaml", "bun.lock", "composer.lock", "cargo.lock",
            "poetry.lock", "uv.lock", "gemfile.lock", "go.sum", "mvnw", "mvnw.cmd", "gradlew", "gradlew.bat");

    private static final Set<String> TEXT_EXTENSIONS = Set.of(
            "java", "kt", "kts", "groovy", "scala", "js", "jsx", "mjs", "cjs", "ts", "tsx", "vue", "svelte",
            "py", "rb", "php", "go", "rs", "c", "h", "cc", "cpp", "cxx", "hpp", "cs", "swift", "m", "mm",
            "dart", "lua", "pl", "r", "jl", "ex", "exs", "erl", "hs", "clj", "ml", "fs", "zig", "sol",
            "sh", "bash", "ps1", "bat", "sql", "graphql", "proto", "html", "css", "scss", "sass", "less",
            "json", "yaml", "yml", "toml", "xml", "ini", "cfg", "conf", "properties", "gradle", "tf",
            "md", "mdx", "rst", "txt", "adoc", "ipynb", "astro", "prisma", "cmake");

    private static final Set<String> TEXT_FILES = Set.of(
            "dockerfile", "makefile", "readme", "license", "gemfile", "rakefile", "procfile", "jenkinsfile",
            ".gitignore", ".dockerignore", ".env.example");

    private static final Pattern GENERATED = Pattern.compile("\\.min\\.|\\.generated\\.|\\.pb\\.go$|_pb2\\.py$");
    private static final Pattern TESTS = Pattern.compile(
            "(^|/)(tests?|__tests__|spec|e2e|examples?|samples?|benchmarks?)/|[._-](test|spec)\\.|[a-z0-9]tests?\\.(java|kt|cs)$");
    private static final Set<String> DATA_EXTENSIONS = Set.of("json", "xml", "txt");
    private static final int MAX_DATA_BYTES = 20 * 1024;

    private static final Set<String> OTHER_EXTENSIONS = Set.of(
            "md", "mdx", "rst", "txt", "adoc", "json", "yaml", "yml", "toml", "xml", "ini", "cfg", "conf",
            "properties", "css", "scss", "sass", "less", "html", "gitignore", "dockerignore", "license");

    private FileFilter() {
    }

    static boolean accepts(String path) {
        String[] parts = path.toLowerCase(Locale.ROOT).split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            if (SKIPPED_FOLDERS.contains(parts[i])) {
                return false;
            }
        }
        String file = parts[parts.length - 1];
        if (SKIPPED_FILES.contains(file) || GENERATED.matcher(file).find()) {
            return false;
        }
        return TEXT_FILES.contains(file)
                || TEXT_EXTENSIONS.contains(file.substring(file.lastIndexOf('.') + 1)) && file.contains(".");
    }

    /** Large data files use many tokens and say little about how the code works. */
    static boolean looksLikeData(String path, int bytes) {
        return bytes > MAX_DATA_BYTES && DATA_EXTENSIONS.contains(extension(path.toLowerCase(Locale.ROOT)));
    }

    /** Lower is more useful: the main readme, then code, then docs and settings, then tests and examples. */
    public static int rank(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.startsWith("readme")) {
            return 0;
        }
        if (TESTS.matcher(lower).find()) {
            return 3;
        }
        return OTHER_EXTENSIONS.contains(extension(lower)) ? 2 : 1;
    }

    private static String extension(String path) {
        String file = path.substring(path.lastIndexOf('/') + 1);
        return file.substring(file.lastIndexOf('.') + 1);
    }

    static boolean looksBinary(byte[] content) {
        for (int i = 0; i < Math.min(content.length, 8000); i++) {
            if (content[i] == 0) {
                return true;
            }
        }
        return false;
    }
}
