package com.incidentcopilot.rag;

public enum RetrievalMode {
    /** Lexical only: great for exact error strings like "HikariPool-1" or "x509". */
    BM25,
    /** Dense embeddings only: great for paraphrased symptoms ("everything got slow after lunch"). */
    VECTOR,
    /** Both, merged with Reciprocal Rank Fusion. */
    HYBRID
}
