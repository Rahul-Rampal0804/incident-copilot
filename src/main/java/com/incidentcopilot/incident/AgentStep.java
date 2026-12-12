package com.incidentcopilot.incident;

import java.time.Instant;

/** One entry in the agent's audit trail, streamed live to the dashboard. */
public record AgentStep(int seq, Instant at, StepType type, String title, String detail) {
}
