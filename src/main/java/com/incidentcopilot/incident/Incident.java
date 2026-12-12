package com.incidentcopilot.incident;

import com.incidentcopilot.alert.Alert;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Aggregate for one incident: the alert, the agent's audit trail, the diagnosis and proposed actions. */
public class Incident {

    private final String id;
    private final Alert alert;
    private final Instant openedAt = Instant.now();
    private final List<AgentStep> steps = new ArrayList<>();
    private final Map<String, PendingAction> actions = new ConcurrentHashMap<>();
    private volatile IncidentStatus status = IncidentStatus.OPEN;
    private volatile Diagnosis diagnosis;
    private volatile TokenUsage usage = TokenUsage.ZERO;
    private volatile Instant finishedAt;
    private final Consumer<AgentStep> listener;

    public Incident(String id, Alert alert, Consumer<AgentStep> listener) {
        this.id = id;
        this.alert = alert;
        this.listener = listener;
    }

    public AgentStep addStep(StepType type, String title, String detail) {
        AgentStep step;
        synchronized (steps) {
            step = new AgentStep(steps.size() + 1, Instant.now(), type, title, detail);
            steps.add(step);
        }
        listener.accept(step);
        return step;
    }

    public List<AgentStep> steps() {
        synchronized (steps) {
            return List.copyOf(steps);
        }
    }

    public String id() { return id; }
    public Alert alert() { return alert; }
    public Instant openedAt() { return openedAt; }
    public IncidentStatus status() { return status; }
    public void status(IncidentStatus s) {
        this.status = s;
        if (s == IncidentStatus.DIAGNOSED || s == IncidentStatus.FAILED) finishedAt = Instant.now();
    }
    public Instant finishedAt() { return finishedAt; }
    public Diagnosis diagnosis() { return diagnosis; }
    public void diagnosis(Diagnosis d) { this.diagnosis = d; }
    public TokenUsage usage() { return usage; }
    public void usage(TokenUsage u) { this.usage = u; }
    public Map<String, PendingAction> actions() { return actions; }
}
