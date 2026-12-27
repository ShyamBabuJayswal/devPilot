package devPilot.backend.ai;

import java.util.ArrayList;
import java.util.List;

import com.openai.client.OpenAIClient;
import com.openai.models.embeddings.EmbeddingCreateParams;
import devPilot.backend.rag.ChunkStore;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/** Spring AI's own OpenAI model fails when an answer has no token count, so this one does not read it. */
class GeminiEmbeddingModel implements EmbeddingModel {
    private final OpenAIClient client;
    private final String model;

    GeminiEmbeddingModel(OpenAIClient client, String model) {
        this.client = client;
        this.model = model;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<String> texts = request.getInstructions();
        var data = client.embeddings().create(EmbeddingCreateParams.builder()
                .model(model)
                .inputOfArrayOfStrings(texts)
                .dimensions(ChunkStore.DIMENSIONS)
                .encodingFormat(EmbeddingCreateParams.EncodingFormat.FLOAT)
                .build()).data();
        if (data.size() != texts.size()) {
            throw new IllegalStateException("Expected " + texts.size() + " embeddings, got " + data.size());
        }
        List<Embedding> result = new ArrayList<>(data.size());
        for (int i = 0; i < data.size(); i++) {
            List<Float> values = data.get(i).embedding();
            float[] vector = new float[values.size()];
            for (int j = 0; j < vector.length; j++) {
                vector[j] = values.get(j);
            }
            result.add(new Embedding(vector, i));
        }
        return new EmbeddingResponse(result);
    }

    @Override
    public float[] embed(Document document) {
        return embed(document.getText());
    }
}
