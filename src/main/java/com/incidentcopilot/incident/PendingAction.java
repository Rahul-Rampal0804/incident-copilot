package com.incidentcopilot.incident;

import com.incidentcopilot.telemetry.RemediationType;

import java.time.Instant;

/** A remediation the agent proposed. Nothing runs until a human approves it. */
public record PendingAction(String id, String incidentId, RemediationType type, String service, String reason,
                            Status status, Instant createdAt, Instant decidedAt, String outcome) {

    public enum Status { PENDING, APPROVED, REJECTED }

    public PendingAction decide(Status newStatus, String outcomeText) {
        return new PendingAction(id, incidentId, type, service, reason, newStatus, createdAt, Instant.now(), outcomeText);
    }
}
