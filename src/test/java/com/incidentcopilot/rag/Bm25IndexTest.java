package com.incidentcopilot.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class Bm25IndexTest {

    private static Chunk chunk(String id, String text) {
        return new Chunk(id, id, id, "s", 0, text);
    }

    @Test
    void ranksExactIdentifierMatchFirst() {
        Bm25Index index = new Bm25Index();
        index.add(chunk("pool", "HikariPool-1 - Connection is not available, request timed out"));
        index.add(chunk("kafka", "Consumer lag grows when a poison message blocks the partition"));
        index.add(chunk("tls", "SSLHandshakeException certificate_expired"));

        List<Bm25Index.Hit> hits = index.search("HikariPool connection timed out", 3);

        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).chunk().id()).isEqualTo("pool");
    }

    @Test
    void rareTermsOutweighCommonTerms() {
        Bm25Index index = new Bm25Index();
        index.add(chunk("a", "service error error error"));
        index.add(chunk("b", "service error x509"));
        index.add(chunk("c", "service error"));

        List<Bm25Index.Hit> hits = index.search("error x509", 3);

        assertThat(hits.get(0).chunk().id()).isEqualTo("b");
    }

    @Test
    void returnsNothingForUnknownTerms() {
        Bm25Index index = new Bm25Index();
        index.add(chunk("a", "database pool"));
        assertThat(index.search("kubernetes", 5)).isEmpty();
    }

    @Test
    void tokenizerKeepsIdentifiersAndTheirParts() {
        assertThat(Tokenizer.tokenize("max.poll.interval.ms exceeded"))
                .contains("max.poll.interval.m", "poll", "interval", "exceed");
        assertThat(Tokenizer.tokenize("HikariPool-1 timeouts")).contains("hikaripool-1", "hikaripool", "timeout");
    }
}
