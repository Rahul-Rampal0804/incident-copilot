package com.incidentcopilot.rag;

import java.util.ArrayList;
import java.util.List;

/**
 * Structure-aware chunker for runbooks.
 *
 * <p>Step 1 splits on markdown headings (## ...), because a runbook section such as "Symptoms" or
 * "Mitigation" is a natural semantic unit. Step 2 splits any section longer than {@code maxChars} on
 * paragraph/line boundaries with {@code overlapChars} of overlap, so no fact is cut in half without
 * context. Fixed-size chunking ignores this structure and measurably hurts retrieval on documents like these.
 */
public class MarkdownChunker {

    private final int maxChars;
    private final int overlapChars;

    public MarkdownChunker(int maxChars, int overlapChars) {
        if (overlapChars >= maxChars) {
            throw new IllegalArgumentException("overlap must be smaller than maxChars");
        }
        this.maxChars = maxChars;
        this.overlapChars = overlapChars;
    }

    public List<Chunk> chunk(KnowledgeDocument doc) {
        List<Chunk> chunks = new ArrayList<>();
        String section = "Overview";
        StringBuilder current = new StringBuilder();
        for (String line : doc.text().split("\n")) {
            if (line.startsWith("# ")) {
                continue; // document title: already carried in docTitle
            }
            if (line.startsWith("## ")) {
                flush(doc, section, current.toString(), chunks);
                section = line.substring(3).trim();
                current.setLength(0);
                continue;
            }
            current.append(line).append('\n');
        }
        flush(doc, section, current.toString(), chunks);
        return chunks;
    }

    private void flush(KnowledgeDocument doc, String section, String body, List<Chunk> out) {
        String text = body.strip();
        if (text.isEmpty()) {
            return;
        }
        for (String piece : splitWithOverlap(text)) {
            int ordinal = out.size();
            out.add(new Chunk(doc.id() + "#" + ordinal, doc.id(), doc.title(), section, ordinal, piece));
        }
    }

    List<String> splitWithOverlap(String text) {
        List<String> pieces = new ArrayList<>();
        if (text.length() <= maxChars) {
            pieces.add(text);
            return pieces;
        }
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + maxChars, text.length());
            if (end < text.length()) {
                // Prefer to break at a line boundary inside the window.
                int newline = text.lastIndexOf('\n', end);
                if (newline > start + maxChars / 2) {
                    end = newline;
                }
            }
            pieces.add(text.substring(start, end).strip());
            if (end >= text.length()) {
                break;
            }
            start = Math.max(end - overlapChars, start + 1);
        }
        return pieces;
    }
}
