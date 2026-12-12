package com.incidentcopilot.rag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Okapi BM25, implemented from the formula rather than pulled from a library so every term is visible:
 *
 * <pre>
 * score(D, Q) = sum over q in Q of  IDF(q) * f(q,D) * (k1 + 1) / (f(q,D) + k1 * (1 - b + b * |D| / avgdl))
 * IDF(q)      = ln( (N - n(q) + 0.5) / (n(q) + 0.5) + 1 )
 * </pre>
 *
 * k1 controls term-frequency saturation, b controls document-length normalisation.
 */
public class Bm25Index {

    public record Hit(Chunk chunk, double score) {
    }

    private final double k1;
    private final double b;
    private final List<Chunk> chunks = new ArrayList<>();
    private final List<Map<String, Integer>> termFreqs = new ArrayList<>();
    private final List<Integer> lengths = new ArrayList<>();
    private final Map<String, Integer> docFreq = new HashMap<>();
    private double totalLength;

    public Bm25Index() {
        this(1.2, 0.75);
    }

    public Bm25Index(double k1, double b) {
        this.k1 = k1;
        this.b = b;
    }

    public synchronized void add(Chunk chunk) {
        List<String> tokens = Tokenizer.tokenize(chunk.indexText());
        Map<String, Integer> tf = new HashMap<>();
        for (String t : tokens) {
            tf.merge(t, 1, Integer::sum);
        }
        tf.keySet().forEach(t -> docFreq.merge(t, 1, Integer::sum));
        chunks.add(chunk);
        termFreqs.add(tf);
        lengths.add(tokens.size());
        totalLength += tokens.size();
    }

    public synchronized List<Hit> search(String query, int k) {
        if (chunks.isEmpty()) {
            return List.of();
        }
        List<String> queryTerms = Tokenizer.tokenize(query).stream().distinct().toList();
        int n = chunks.size();
        double avgdl = totalLength / n;
        List<Hit> hits = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Map<String, Integer> tf = termFreqs.get(i);
            double score = 0;
            for (String q : queryTerms) {
                Integer f = tf.get(q);
                if (f == null) {
                    continue;
                }
                int df = docFreq.getOrDefault(q, 0);
                double idf = Math.log((n - df + 0.5) / (df + 0.5) + 1.0);
                double norm = f + k1 * (1 - b + b * lengths.get(i) / avgdl);
                score += idf * (f * (k1 + 1)) / norm;
            }
            if (score > 0) {
                hits.add(new Hit(chunks.get(i), score));
            }
        }
        hits.sort(Comparator.comparingDouble(Hit::score).reversed());
        return hits.size() > k ? hits.subList(0, k) : hits;
    }

    public synchronized int size() {
        return chunks.size();
    }
}
