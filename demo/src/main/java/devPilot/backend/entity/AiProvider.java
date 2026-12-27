package devPilot.backend.entity;

/** GEMINI is free with daily limits and is used first. OPENAI is paid and takes over when Gemini runs out. */
public enum AiProvider {
    GEMINI("Gemini", "GEMINI_API_KEY"),
    OPENAI("OpenAI", "OPENAI_API_KEY");

    public final String label;
    public final String keyName;

    AiProvider(String label, String keyName) {
        this.label = label;
        this.keyName = keyName;
    }
}
