package com.incidentcopilot.rag;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Exact (brute-force) cosine search. For a knowledge base of a few thousand chunks this is faster than
 * any network hop to a vector database; past ~100k chunks you would switch to an ANN index (HNSW).
 */
@Component
@ConditionalOnProperty(name = "copilot.vector-store", havingValue = "memory", matchIfMissing = true)
public class InMemoryVectorStore implements VectorStore {

    private record Entry(Chunk chunk, float[] vector) {
    }

    private final List<Entry> entries = new CopyOnWriteArrayList<>();

    @Override
    public void add(Chunk chunk, float[] embedding) {
        entries.add(new Entry(chunk, embedding));
    }

    @Override
    public List<Hit> search(float[] query, int k) {
        List<Hit> hits = new ArrayList<>(entries.size());
        for (Entry e : entries) {
            hits.add(new Hit(e.chunk(), dot(query, e.vector())));
        }
        hits.sort(Comparator.comparingDouble(Hit::similarity).reversed());
        return hits.size() > k ? hits.subList(0, k) : hits;
    }

    @Override
    public void clear() {
        entries.clear();
    }

    static double dot(float[] a, float[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) s += a[i] * b[i];
        return s;
    }
}
