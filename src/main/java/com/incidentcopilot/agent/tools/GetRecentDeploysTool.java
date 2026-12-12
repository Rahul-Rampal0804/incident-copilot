package com.incidentcopilot.agent.tools;

import com.incidentcopilot.agent.AgentTool;
import com.incidentcopilot.agent.ToolOutput;
import com.incidentcopilot.incident.Incident;
import com.incidentcopilot.telemetry.Deploy;
import com.incidentcopilot.telemetry.TelemetryStore;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class GetRecentDeploysTool implements AgentTool {

    private final TelemetryStore telemetry;

    public GetRecentDeploysTool(TelemetryStore telemetry) {
        this.telemetry = telemetry;
    }

    @Override
    public String name() {
        return "get_recent_deploys";
    }

    @Override
    public String description() {
        return "Deploys within the last N hours, newest first, with version, author and change summary. "
                + "Use service '*' to see deploys of all services, including upstream producers.";
    }

    @Override
    public Map<String, Object> properties() {
        List<String> services = new ArrayList<>(TelemetryStore.SERVICES);
        services.add("*");
        return Map.of(
                "service", AgentTool.enumOf("Service name, or '*' for all.", services),
                "hours", AgentTool.integer("Look-back window in hours (1-168)."));
    }

    @Override
    public List<String> required() {
        return List.of("service", "hours");
    }

    @Override
    public ToolOutput execute(Map<String, Object> input, Incident incident) {
        int hours = Math.max(1, Math.min(168, ((Number) input.get("hours")).intValue()));
        List<Deploy> deploys = telemetry.recentDeploys((String) input.get("service"), hours);
        if (deploys.isEmpty()) {
            return ToolOutput.untrusted("No deploys in the last " + hours + " hours.");
        }
        StringBuilder sb = new StringBuilder();
        Instant now = Instant.now();
        for (Deploy d : deploys) {
            sb.append(SearchLogsTool.ago(now, d.deployedAt())).append(": ").append(d.service()).append(' ').append(d.version())
                    .append(" by ").append(d.author()).append(" - ").append(d.changeSummary()).append('\n');
        }
        return ToolOutput.untrusted(sb.toString());
    }
}
