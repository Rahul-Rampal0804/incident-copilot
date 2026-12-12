package com.incidentcopilot.rag;

import com.incidentcopilot.config.CopilotProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hybrid retrieval: BM25 and dense vectors each return a candidate list, merged with
 * Reciprocal Rank Fusion (RRF): {@code score(d) = sum over retrievers of 1 / (k + rank(d))}.
 *
 * <p>RRF only uses ranks, so it needs no score calibration between BM25 (unbounded) and cosine
 * similarity (-1..1). Results are then de-duplicated per document so the agent sees several
 * different runbooks rather than five chunks of the same one.
 */
@Component
public class HybridRetriever {

    private static final int CANDIDATES = 20;

    private final Bm25Index bm25;
    private final VectorStore vectors;
    private final EmbeddingService embeddings;
    private final int rrfK;

    public HybridRetriever(Bm25Index bm25, VectorStore vectors, EmbeddingService embeddings, CopilotProperties props) {
        this.bm25 = bm25;
        this.vectors = vectors;
        this.embeddings = embeddings;
        this.rrfK = props.retrieval().rrfK();
    }

    public List<RetrievedChunk> search(String query, int k, RetrievalMode mode) {
        List<Chunk> bm25Ranked = mode == RetrievalMode.VECTOR ? List.of()
                : bm25.search(query, CANDIDATES).stream().map(Bm25Index.Hit::chunk).toList();
        List<Chunk> vectorRanked = mode == RetrievalMode.BM25 ? List.of()
                : vectors.search(embeddings.embed(query), CANDIDATES).stream().map(VectorStore.Hit::chunk).toList();
        return dedupeByDocument(fuse(bm25Ranked, vectorRanked, rrfK), k);
    }

    /** Reciprocal Rank Fusion of two ranked lists. Package-private for unit tests. */
    static List<RetrievedChunk> fuse(List<Chunk> bm25Ranked, List<Chunk> vectorRanked, int rrfK) {
        Map<String, Chunk> byId = new LinkedHashMap<>();
        Map<String, Double> scores = new HashMap<>();
        Map<String, Integer> bmRank = new HashMap<>();
        Map<String, Integer> vecRank = new HashMap<>();
        for (int i = 0; i < bm25Ranked.size(); i++) {
            Chunk c = bm25Ranked.get(i);
            byId.putIfAbsent(c.id(), c);
            bmRank.put(c.id(), i + 1);
            scores.merge(c.id(), 1.0 / (rrfK + i + 1), Double::sum);
        }
        for (int i = 0; i < vectorRanked.size(); i++) {
            Chunk c = vectorRanked.get(i);
            byId.putIfAbsent(c.id(), c);
            vecRank.put(c.id(), i + 1);
            scores.merge(c.id(), 1.0 / (rrfK + i + 1), Double::sum);
        }
        List<RetrievedChunk> out = new ArrayList<>();
        byId.forEach((id, c) -> out.add(new RetrievedChunk(c, scores.get(id),
                bmRank.getOrDefault(id, 0), vecRank.getOrDefault(id, 0))));
        out.sort(Comparator.comparingDouble(RetrievedChunk::score).reversed());
        return out;
    }

    /** Keep the best chunk per document, up to k documents. */
    static List<RetrievedChunk> dedupeByDocument(List<RetrievedChunk> ranked, int k) {
        Map<String, RetrievedChunk> best = new LinkedHashMap<>();
        for (RetrievedChunk r : ranked) {
            best.putIfAbsent(r.chunk().docId(), r);
            if (best.size() == k) break;
        }
        return new ArrayList<>(best.values());
    }
}
