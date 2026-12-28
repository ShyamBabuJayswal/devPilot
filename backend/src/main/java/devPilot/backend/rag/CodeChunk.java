package devPilot.backend.rag;

import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** A piece of one file. Line numbers start at 1 and include both ends. */
public record CodeChunk(String path, int startLine, int endLine, String content) {

    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final int MAX_COLUMNS = 300;

    /**
     * The text turned into an embedding: the path helps questions that name a file. To use fewer tokens, it leaves
     * out indentation and lines without words, such as a closing bracket. Answers still use the full content.
     */
    public String embeddingText() {
        return "File: " + path + "\n" + content.lines()
                .filter(line -> line.chars().anyMatch(Character::isLetterOrDigit))
                .map(line -> SPACES.matcher(line.strip()).replaceAll(" "))
                .map(line -> line.length() > MAX_COLUMNS ? line.substring(0, MAX_COLUMNS) : line)
                .collect(Collectors.joining("\n"));
    }
}
