package com.incidentcopilot.incident;

import com.incidentcopilot.telemetry.RemediationType;
import com.incidentcopilot.telemetry.Scenario;
import com.incidentcopilot.telemetry.ScenarioCatalog;
import com.incidentcopilot.telemetry.TelemetryStore;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Human-in-the-loop gate. The agent can only <em>propose</em>; execution happens here, after a person approves.
 * In this simulation, executing the action that actually fixes the scenario makes the telemetry recover;
 * any other action "runs" but changes nothing, just like restarting a pod does not fix an expired certificate.
 */
@Service
public class RemediationService {

    private final IncidentRepository repository;
    private final ScenarioCatalog scenarios;
    private final TelemetryStore telemetry;

    public RemediationService(IncidentRepository repository, ScenarioCatalog scenarios, TelemetryStore telemetry) {
        this.repository = repository;
        this.scenarios = scenarios;
        this.telemetry = telemetry;
    }

    public PendingAction propose(Incident incident, RemediationType type, String service, String reason) {
        PendingAction action = new PendingAction("act-" + UUID.randomUUID().toString().substring(0, 8), incident.id(),
                type, service, reason, PendingAction.Status.PENDING, Instant.now(), null, null);
        incident.actions().put(action.id(), action);
        incident.addStep(StepType.APPROVAL, "Awaiting human approval: " + type + " on " + service, reason);
        return action;
    }

    public PendingAction approve(String actionId, String approver) {
        Incident incident = repository.findByActionId(actionId).orElseThrow(() -> new NoSuchElementException(actionId));
        PendingAction action = incident.actions().get(actionId);
        requirePending(action);
        Scenario scenario = scenarios.find(incident.alert().scenarioId()).orElse(null);
        boolean fixes = scenario != null && scenario.correctFix() == action.type() && scenario.service().equals(action.service());
        String outcome;
        if (fixes) {
            scenario.recover().accept(telemetry);
            incident.status(IncidentStatus.RESOLVED);
            outcome = "Executed. Signals recovered to baseline.";
        } else {
            telemetry.log(action.service(), "INFO", "Operator action " + action.type() + " completed", Duration.ZERO);
            outcome = "Executed. No improvement observed in the alerting signals.";
        }
        PendingAction decided = action.decide(PendingAction.Status.APPROVED, outcome);
        incident.actions().put(actionId, decided);
        incident.addStep(StepType.APPROVAL, "Approved by " + approver + ": " + action.type() + " on " + action.service(), outcome);
        return decided;
    }

    public PendingAction reject(String actionId, String approver) {
        Incident incident = repository.findByActionId(actionId).orElseThrow(() -> new NoSuchElementException(actionId));
        PendingAction action = incident.actions().get(actionId);
        requirePending(action);
        PendingAction decided = action.decide(PendingAction.Status.REJECTED, "Rejected; nothing executed.");
        incident.actions().put(actionId, decided);
        incident.addStep(StepType.APPROVAL, "Rejected by " + approver + ": " + action.type() + " on " + action.service(), "");
        return decided;
    }

    private static void requirePending(PendingAction action) {
        if (action.status() != PendingAction.Status.PENDING) {
            throw new IllegalStateException("Action " + action.id() + " is already " + action.status());
        }
    }
}
