package com.incidentcopilot.eval;

import com.incidentcopilot.rag.RetrievalMode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Retrieval quality gate that runs in CI (no API key needed). Boots the full Spring context, so it also
 * checks that the application wires up. If a change to chunking, tokenisation or fusion makes retrieval
 * worse, this test fails.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class RetrievalEvalTest {

    @Autowired
    RetrievalEvaluator evaluator;

    @Test
    void hybridRetrievalBeatsEachSingleRetriever() {
        int k = 3;
        Map<RetrievalMode, RetrievalEvaluator.ModeResult> results = evaluator.evaluateAll(k).stream()
                .collect(Collectors.toMap(RetrievalEvaluator.ModeResult::mode, Function.identity()));

        System.out.printf("%nRetrieval eval (%d queries, k=%d)%n", evaluator.cases().size(), k);
        System.out.printf("%-7s %8s %10s %6s%n", "mode", "hit@k", "recall@k", "MRR");
        for (RetrievalEvaluator.ModeResult r : List.copyOf(results.values())) {
            System.out.printf("%-7s %7.1f%% %9.1f%% %6.3f%n", r.mode(), r.hitAtK() * 100, r.recallAtK() * 100, r.mrr());
            r.misses().forEach(m -> System.out.printf("   miss: %s -> %s%n", m.query(), m.got()));
        }

        var hybrid = results.get(RetrievalMode.HYBRID);
        var bm25 = results.get(RetrievalMode.BM25);
        var vector = results.get(RetrievalMode.VECTOR);
        assertThat(hybrid.recallAtK()).isGreaterThanOrEqualTo(Math.max(bm25.recallAtK(), vector.recallAtK()));
        assertThat(hybrid.hitAtK()).isGreaterThanOrEqualTo(0.9);
    }
}
