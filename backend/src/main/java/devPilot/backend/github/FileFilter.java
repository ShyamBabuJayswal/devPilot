package devPilot.backend.github;

import java.util.Locale;
import java.util.Set;

/** Decides which files are worth indexing. */
final class FileFilter {
    private static final Set<String> SKIPPED_FOLDERS = Set.of(
            "node_modules", "vendor", "dist", "build", "target", "out", "bin", "obj", "coverage",
            ".git", ".idea", ".vscode", ".next", ".gradle", "__pycache__", ".venv", "venv", "third_party");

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
        if (SKIPPED_FILES.contains(file) || file.contains(".min.")) {
            return false;
        }
        return TEXT_FILES.contains(file)
                || TEXT_EXTENSIONS.contains(file.substring(file.lastIndexOf('.') + 1)) && file.contains(".");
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
