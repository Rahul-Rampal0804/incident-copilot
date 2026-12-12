package com.incidentcopilot.agent.tools;

import com.incidentcopilot.agent.AgentTool;
import com.incidentcopilot.agent.ToolOutput;
import com.incidentcopilot.incident.Diagnosis;
import com.incidentcopilot.incident.Incident;
import com.incidentcopilot.incident.StepType;
import com.incidentcopilot.telemetry.RootCause;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * The agent's final answer, as a tool call with a strict schema. Using a tool (rather than parsing free text)
 * gives a typed, validated result that the dashboard renders and the eval grades automatically.
 */
@Component
public class SubmitDiagnosisTool implements AgentTool {

    public static final String NAME = "submit_diagnosis";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String description() {
        return "Submit the final diagnosis. Call exactly once, at the end of the investigation. "
                + "Use UNKNOWN with low confidence if the evidence is insufficient rather than guessing.";
    }

    @Override
    public Map<String, Object> properties() {
        return Map.of(
                "root_cause", AgentTool.enumOf("Root-cause category.", Arrays.stream(RootCause.values()).map(Enum::name).toList()),
                "confidence", AgentTool.number("0.0 to 1.0."),
                "summary", AgentTool.string("2-4 sentences: what broke, why, and the blast radius."),
                "evidence", AgentTool.stringArray("Specific observations (metric values, log lines, deploys) supporting the conclusion."),
                "runbooks_cited", AgentTool.stringArray("doc_id values of runbooks/postmortems used."),
                "recommended_action", AgentTool.string("What the on-call engineer should do next."));
    }

    @Override
    public List<String> required() {
        return List.of("root_cause", "confidence", "summary", "evidence", "runbooks_cited", "recommended_action");
    }

    @Override
    @SuppressWarnings("unchecked")
    public ToolOutput execute(Map<String, Object> input, Incident incident) {
        RootCause cause;
        try {
            cause = RootCause.valueOf((String) input.get("root_cause"));
        } catch (IllegalArgumentException e) {
            return ToolOutput.error("Unknown root_cause");
        }
        double confidence = Math.max(0, Math.min(1, ((Number) input.get("confidence")).doubleValue()));
        Diagnosis d = new Diagnosis(cause, confidence, (String) input.get("summary"),
                (List<String>) input.get("evidence"), (List<String>) input.get("runbooks_cited"),
                (String) input.get("recommended_action"));
        incident.diagnosis(d);
        incident.addStep(StepType.DIAGNOSIS, cause + " (confidence " + Math.round(confidence * 100) + "%)", d.summary());
        return ToolOutput.trusted("Diagnosis recorded.");
    }
}
