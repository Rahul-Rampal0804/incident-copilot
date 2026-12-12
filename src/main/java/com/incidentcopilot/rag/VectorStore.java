package com.incidentcopilot.rag;

import java.util.List;

/** Dense-vector index. Implementations: in-memory (default) and PostgreSQL + pgvector ("infra" profile). */
public interface VectorStore {

    record Hit(Chunk chunk, double similarity) {
    }

    void add(Chunk chunk, float[] embedding);

    List<Hit> search(float[] query, int k);

    void clear();
}
