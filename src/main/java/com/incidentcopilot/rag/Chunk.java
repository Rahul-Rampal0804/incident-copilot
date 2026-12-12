package com.incidentcopilot.rag;

/**
 * A retrievable unit. {@code section} is the markdown heading the chunk came from; it is prepended to the
 * text that gets embedded and indexed, so a chunk like "Mitigation" still knows which runbook it belongs to.
 */
public record Chunk(String id, String docId, String docTitle, String section, int ordinal, String text) {

    /** The text that is actually indexed and embedded (contextual chunk header + body). */
    public String indexText() {
        return docTitle + " > " + section + "\n" + text;
    }
}
