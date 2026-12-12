package com.incidentcopilot.api;

import com.incidentcopilot.eval.RetrievalEvaluator;
import com.incidentcopilot.rag.HybridRetriever;
import com.incidentcopilot.rag.KnowledgeBase;
import com.incidentcopilot.rag.RetrievalMode;
import com.incidentcopilot.rag.RetrievedChunk;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/knowledge")
public class KnowledgeController {

    private final HybridRetriever retriever;
    private final KnowledgeBase knowledgeBase;
    private final RetrievalEvaluator evaluator;

    public KnowledgeController(HybridRetriever retriever, KnowledgeBase knowledgeBase, RetrievalEvaluator evaluator) {
        this.retriever = retriever;
        this.knowledgeBase = knowledgeBase;
        this.evaluator = evaluator;
    }

    /** Debug retrieval: compare modes side by side, e.g. /api/knowledge/search?q=x509&mode=VECTOR */
    @GetMapping("/search")
    public List<RetrievedChunk> search(@RequestParam String q,
                                       @RequestParam(defaultValue = "HYBRID") RetrievalMode mode,
                                       @RequestParam(defaultValue = "5") int k) {
        return retriever.search(q, k, mode);
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return Map.of("documents", knowledgeBase.documents().size(), "chunks", knowledgeBase.chunkCount());
    }

    /** Runs the retrieval eval set and returns recall@k / MRR for BM25, vector and hybrid. */
    @GetMapping("/eval")
    public List<RetrievalEvaluator.ModeResult> eval(@RequestParam(defaultValue = "3") int k) {
        return evaluator.evaluateAll(k);
    }
}
