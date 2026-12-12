package com.incidentcopilot.rag;

import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import org.springframework.stereotype.Component;

/**
 * Sentence embeddings with all-MiniLM-L6-v2 (384 dimensions), running inside the JVM through ONNX Runtime.
 * No API key, no network call, ~5 ms per chunk on a laptop. Vectors are L2-normalised so that
 * cosine similarity equals the dot product.
 */
@Component
public class EmbeddingService {

    public static final int DIMENSIONS = 384;

    private final AllMiniLmL6V2EmbeddingModel model = new AllMiniLmL6V2EmbeddingModel();

    public float[] embed(String text) {
        float[] v = model.embed(text).content().vector();
        return normalize(v);
    }

    static float[] normalize(float[] v) {
        double sum = 0;
        for (float x : v) sum += x * x;
        double norm = Math.sqrt(sum);
        if (norm == 0) return v;
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) out[i] = (float) (v[i] / norm);
        return out;
    }
}
