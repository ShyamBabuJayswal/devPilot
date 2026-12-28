package devPilot.backend.rag;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

/** Splits a file into overlapping groups of whole lines. */
@Component
public class CodeChunker {
    static final int MAX_LINES = 100;
    static final int MAX_CHARS = 3600;
    static final int OVERLAP_LINES = 5;
    /** A shorter rest of a file joins the chunk before it. */
    static final int MIN_REST_LINES = 20;
    static final int MIN_REST_CHARS = 700;

    public List<CodeChunk> split(String path, String text) {
        String[] lines = text.split("\\R", -1);
        List<CodeChunk> chunks = new ArrayList<>();
        int start = 0;
        while (start < lines.length) {
            StringBuilder content = new StringBuilder();
            int end = start;
            while (end < lines.length && end - start < MAX_LINES) {
                String line = shorten(lines[end]);
                if (end > start && content.length() + line.length() + 1 > MAX_CHARS) {
                    break;
                }
                content.append(line).append('\n');
                end++;
            }
            if (isShortRest(lines, end)) {
                for (; end < lines.length; end++) {
                    content.append(lines[end]).append('\n');
                }
            }
            if (!content.toString().isBlank()) {
                chunks.add(new CodeChunk(path, start + 1, end, content.toString().stripTrailing()));
            }
            if (end >= lines.length) {
                break;
            }
            start = Math.max(start + 1, end - OVERLAP_LINES);
        }
        return chunks;
    }

    private static boolean isShortRest(String[] lines, int from) {
        if (lines.length - from > MIN_REST_LINES) {
            return false;
        }
        int characters = 0;
        for (int i = from; i < lines.length; i++) {
            characters += lines[i].length() + 1;
        }
        return characters <= MIN_REST_CHARS;
    }

    /** Very long lines are usually data or minified code. */
    private static String shorten(String line) {
        return line.length() <= MAX_CHARS ? line : line.substring(0, MAX_CHARS);
    }
}
