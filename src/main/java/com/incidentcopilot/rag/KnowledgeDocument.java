package com.incidentcopilot.rag;

/** A source document: one runbook or postmortem. {@code id} is the file name without extension. */
public record KnowledgeDocument(String id, String title, String type, String text) {
}
