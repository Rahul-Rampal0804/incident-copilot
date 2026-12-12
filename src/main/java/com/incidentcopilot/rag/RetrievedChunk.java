package com.incidentcopilot.rag;

/**
 * A search hit. Ranks are 1-based and 0 when the retriever did not return the chunk, so the fusion
 * step is explainable in the UI ("found by BM25 at #1, vector at #4").
 */
public record RetrievedChunk(Chunk chunk, double score, int bm25Rank, int vectorRank) {
}
