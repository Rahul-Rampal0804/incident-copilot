package com.incidentcopilot.eval;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.incidentcopilot.rag.HybridRetriever;
import com.incidentcopilot.rag.RetrievalMode;
import com.incidentcopilot.rag.RetrievedChunk;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Offline retrieval evaluation. Each case is a query plus the documents a good retriever should return.
 * Metrics (document level):
 * <ul>
 *   <li><b>hit@k</b>: share of queries with at least one relevant document in the top k.</li>
 *   <li><b>recall@k</b>: share of all relevant documents that appear in the top k, averaged over queries.</li>
 *   <li><b>MRR</b>: mean of 1/rank of the first relevant document (0 if none in the top k).</li>
 * </ul>
 * Needs no API key, so it runs in CI on every commit (see RetrievalEvalTest).
 */
@Component
public class RetrievalEvaluator {

    public record EvalCase(String query, List<String> relevant) {
    }

    public record Miss(String query, List<String> expected, List<String> got) {
    }

    public record ModeResult(RetrievalMode mode, int k, int cases, double hitAtK, double recallAtK, double mrr,
                             List<Miss> misses) {
    }

    private final HybridRetriever retriever;
    private final List<EvalCase> cases;

    public RetrievalEvaluator(HybridRetriever retriever, ObjectMapper json) {
        this.retriever = retriever;
        this.cases = load(json);
    }

    public List<ModeResult> evaluateAll(int k) {
        List<ModeResult> results = new ArrayList<>();
        for (RetrievalMode mode : RetrievalMode.values()) {
            results.add(evaluate(mode, k));
        }
        return results;
    }

    public ModeResult evaluate(RetrievalMode mode, int k) {
        double hits = 0, recall = 0, rr = 0;
        List<Miss> misses = new ArrayList<>();
        for (EvalCase c : cases) {
            List<String> got = retriever.search(c.query(), k, mode).stream().map(RetrievedChunk::chunk)
                    .map(ch -> ch.docId()).toList();
            Set<String> relevant = Set.copyOf(c.relevant());
            long found = got.stream().filter(relevant::contains).count();
            recall += (double) found / relevant.size();
            int firstRank = 0;
            for (int i = 0; i < got.size(); i++) {
                if (relevant.contains(got.get(i))) {
                    firstRank = i + 1;
                    break;
                }
            }
            if (firstRank > 0) {
                hits++;
                rr += 1.0 / firstRank;
            } else {
                misses.add(new Miss(c.query(), c.relevant(), got));
            }
        }
        int n = cases.size();
        return new ModeResult(mode, k, n, hits / n, recall / n, rr / n, misses);
    }

    public List<EvalCase> cases() {
        return cases;
    }

    private static List<EvalCase> load(ObjectMapper json) {
        try (InputStream in = new ClassPathResource("eval/retrieval-eval.json").getInputStream()) {
            return json.readValue(in, new TypeReference<>() {
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
