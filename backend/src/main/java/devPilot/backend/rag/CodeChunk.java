package devPilot.backend.rag;

/** A piece of one file. Line numbers start at 1 and include both ends. */
public record CodeChunk(String path, int startLine, int endLine, String content) {

    /** The text turned into an embedding: the path helps questions that name a file. */
    public String embeddingText() {
        return "File: " + path + "\n" + content;
    }
}
