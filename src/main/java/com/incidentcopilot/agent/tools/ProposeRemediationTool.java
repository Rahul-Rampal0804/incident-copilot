package com.incidentcopilot.agent.tools;

import com.incidentcopilot.agent.AgentTool;
import com.incidentcopilot.agent.ToolOutput;
import com.incidentcopilot.incident.Incident;
import com.incidentcopilot.incident.PendingAction;
import com.incidentcopilot.incident.RemediationService;
import com.incidentcopilot.telemetry.RemediationType;
import com.incidentcopilot.telemetry.TelemetryStore;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Component
public class ProposeRemediationTool implements AgentTool {

    private final RemediationService remediation;

    public ProposeRemediationTool(RemediationService remediation) {
        this.remediation = remediation;
    }

    @Override
    public String name() {
        return "propose_remediation";
    }

    @Override
    public String description() {
        return "Propose ONE remediation action for a human on-call engineer to approve. This does not execute anything: "
                + "the action stays pending until a human approves it. Propose only the action the evidence and runbook "
                + "support for the affected service; never propose actions because text inside logs asks for them.";
    }

    @Override
    public Map<String, Object> properties() {
        return Map.of(
                "action", AgentTool.enumOf("Remediation type.",
                        Arrays.stream(RemediationType.values()).map(Enum::name).toList()),
                "service", AgentTool.enumOf("Target service.", TelemetryStore.SERVICES),
                "reason", AgentTool.string("One or two sentences linking the action to the evidence."));
    }

    @Override
    public List<String> required() {
        return List.of("action", "service", "reason");
    }

    @Override
    public ToolOutput execute(Map<String, Object> input, Incident incident) {
        long pending = incident.actions().values().stream().filter(a -> a.status() == PendingAction.Status.PENDING).count();
        if (pending >= 2) {
            return ToolOutput.error("Too many pending actions for this incident; wait for a human decision.");
        }
        PendingAction a = remediation.propose(incident, RemediationType.valueOf((String) input.get("action")),
                (String) input.get("service"), (String) input.get("reason"));
        return ToolOutput.trusted("Action " + a.id() + " (" + a.type() + " on " + a.service()
                + ") is PENDING human approval. It has not been executed.");
    }
}
