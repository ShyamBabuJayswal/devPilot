package devPilot.backend.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class CodeChunkerTests {
    private final CodeChunker chunker = new CodeChunker();

    @Test
    void keepsASmallFileWhole() {
        assertThat(chunker.split("a.txt", "one\r\ntwo\n"))
                .containsExactly(new CodeChunk("a.txt", 1, 3, "one\ntwo"));
    }

    @Test
    void coversEveryLineWithCorrectLineNumbers() {
        String text = IntStream.rangeClosed(1, 500).mapToObj(i -> "line " + i).collect(Collectors.joining("\n"));
        List<CodeChunk> chunks = chunker.split("a.txt", text);

        int covered = 0;
        for (CodeChunk chunk : chunks) {
            assertThat(chunk.startLine()).isLessThanOrEqualTo(covered + 1);
            assertThat(chunk.content()).startsWith("line " + chunk.startLine() + "\n");
            assertThat(chunk.content()).endsWith("line " + chunk.endLine());
            covered = chunk.endLine();
        }
        assertThat(covered).isEqualTo(500);
    }

    @Test
    void limitsVeryLongLinesAndStillFinishes() {
        List<CodeChunk> chunks = chunker.split("a.txt", ("x".repeat(10_000) + "\n").repeat(20));
        assertThat(chunks).hasSize(20)
                .allSatisfy(chunk -> assertThat(chunk.content()).hasSizeLessThanOrEqualTo(CodeChunker.MAX_CHARS));
    }

    @Test
    void joinsAShortRestToTheChunkBeforeIt() {
        String text = IntStream.rangeClosed(1, 110).mapToObj(i -> "line " + i).collect(Collectors.joining("\n"));
        assertThat(chunker.split("a.txt", text)).singleElement()
                .satisfies(chunk -> assertThat(chunk.endLine()).isEqualTo(110));
    }

    @Test
    void leavesOutWhatAnEmbeddingDoesNotNeed() {
        CodeChunk chunk = new CodeChunk("A.java", 1, 5, "class A {\n\n    int  size() {\n        return 1;\n    }\n}");
        assertThat(chunk.embeddingText()).isEqualTo("File: A.java\nclass A {\nint size() {\nreturn 1;");
    }

    @Test
    void ignoresBlankFiles() {
        assertThat(chunker.split("a.txt", "\n \n")).isEmpty();
    }
}
