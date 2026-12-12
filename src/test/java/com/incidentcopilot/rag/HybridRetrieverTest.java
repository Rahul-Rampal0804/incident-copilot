package com.incidentcopilot.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HybridRetrieverTest {

    private static Chunk c(String id, String doc) {
        return new Chunk(id, doc, doc, "s", 0, id);
    }

    @Test
    void rrfRewardsAgreementBetweenRetrievers() {
        Chunk a = c("a", "d1"), b = c("b", "d2"), x = c("x", "d3");
        // "b" is 2nd in both lists, "a" is 1st in BM25 only, "x" 1st in vector only.
        List<RetrievedChunk> fused = HybridRetriever.fuse(List.of(a, b), List.of(x, b), 60);

        assertThat(fused.get(0).chunk().id()).isEqualTo("b");
        assertThat(fused.get(0).bm25Rank()).isEqualTo(2);
        assertThat(fused.get(0).vectorRank()).isEqualTo(2);
        assertThat(fused.get(0).score()).isEqualTo(2.0 / 62, org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test
    void dedupeKeepsBestChunkPerDocument() {
        List<RetrievedChunk> ranked = List.of(
                new RetrievedChunk(c("a1", "A"), 0.9, 1, 0),
                new RetrievedChunk(c("a2", "A"), 0.8, 2, 0),
                new RetrievedChunk(c("b1", "B"), 0.7, 3, 0));

        List<RetrievedChunk> out = HybridRetriever.dedupeByDocument(ranked, 5);

        assertThat(out).extracting(r -> r.chunk().id()).containsExactly("a1", "b1");
    }
}
