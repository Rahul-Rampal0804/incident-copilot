package com.incidentcopilot.incident;

import com.incidentcopilot.alert.Alert;

import java.time.Instant;
import java.util.List;

/** JSON shape returned by the REST API. */
public record IncidentView(String id, Alert alert, IncidentStatus status, Instant openedAt, Instant finishedAt,
                           Diagnosis diagnosis, TokenUsage usage, List<PendingAction> actions, List<AgentStep> steps) {

    public static IncidentView of(Incident i, boolean withSteps) {
        return new IncidentView(i.id(), i.alert(), i.status(), i.openedAt(), i.finishedAt(), i.diagnosis(), i.usage(),
                i.actions().values().stream().sorted((a, b) -> a.createdAt().compareTo(b.createdAt())).toList(),
                withSteps ? i.steps() : List.of());
    }
}
