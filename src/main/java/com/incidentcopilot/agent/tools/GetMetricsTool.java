package com.incidentcopilot.agent.tools;

import com.incidentcopilot.agent.AgentTool;
import com.incidentcopilot.agent.ToolOutput;
import com.incidentcopilot.incident.Incident;
import com.incidentcopilot.telemetry.TelemetryStore;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class GetMetricsTool implements AgentTool {

    private final TelemetryStore telemetry;

    public GetMetricsTool(TelemetryStore telemetry) {
        this.telemetry = telemetry;
    }

    @Override
    public String name() {
        return "get_metrics";
    }

    @Override
    public String description() {
        return "Current metric values for one service: error rate, p99 latency, CPU, JVM heap after GC, pod restarts, "
                + "plus service-specific metrics (connection pool, cache, TLS). Healthy baselines: error rate ~0.002, "
                + "p99 ~180 ms, heap after GC ~0.4.";
    }

    @Override
    public Map<String, Object> properties() {
        return Map.of("service", AgentTool.enumOf("Service name.", TelemetryStore.SERVICES));
    }

    @Override
    public List<String> required() {
        return List.of("service");
    }

    @Override
    public ToolOutput execute(Map<String, Object> input, Incident incident) {
        StringBuilder sb = new StringBuilder();
        telemetry.metrics((String) input.get("service")).forEach((k, v) -> sb.append(k).append(" = ").append(v).append('\n'));
        return ToolOutput.trusted(sb.isEmpty() ? "No metrics." : sb.toString());
    }
}
