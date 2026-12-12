package com.incidentcopilot.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MarkdownChunkerTest {

    @Test
    void splitsOnHeadingsAndKeepsSectionNames() {
        String md = "# Runbook: X\n\nintro\n\n## Symptoms\n- slow\n\n## Mitigation\n- restart\n";
        List<Chunk> chunks = new MarkdownChunker(1000, 100).chunk(new KnowledgeDocument("x", "Runbook: X", "runbook", md));

        assertThat(chunks).extracting(Chunk::section).containsExactly("Overview", "Symptoms", "Mitigation");
        assertThat(chunks.get(1).indexText()).startsWith("Runbook: X > Symptoms");
    }

    @Test
    void longSectionsAreSplitWithOverlap() {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < 40; i++) body.append("line number ").append(i).append(" with some words\n");
        List<String> pieces = new MarkdownChunker(300, 60).splitWithOverlap(body.toString());

        assertThat(pieces.size()).isGreaterThan(3);
        assertThat(pieces).allSatisfy(p -> assertThat(p.length()).isLessThanOrEqualTo(300));
        // overlap: the start of each piece appears near the end of the previous one
        String tailOfFirst = pieces.get(0).substring(pieces.get(0).length() - 30);
        assertThat(pieces.get(1)).contains(tailOfFirst.substring(tailOfFirst.indexOf('\n') + 1).trim().split("\n")[0]);
    }
}
