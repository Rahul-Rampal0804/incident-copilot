package com.incidentcopilot.agent.tools;

import com.incidentcopilot.agent.AgentTool;
import com.incidentcopilot.agent.ToolOutput;
import com.incidentcopilot.incident.Incident;
import com.incidentcopilot.telemetry.TelemetryStore;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class GetConsumerLagTool implements AgentTool {

    private final TelemetryStore telemetry;

    public GetConsumerLagTool(TelemetryStore telemetry) {
        this.telemetry = telemetry;
    }

    @Override
    public String name() {
        return "get_kafka_consumer_lag";
    }

    @Override
    public String description() {
        return "Per-partition lag (records behind) for a Kafka consumer group. Lag concentrated on one partition "
                + "usually indicates a poison message; lag on all partitions indicates slow processing.";
    }

    @Override
    public Map<String, Object> properties() {
        return Map.of("consumer_group", AgentTool.enumOf("Consumer group id.",
                List.of("inventory-order-events", "notification-email-events")));
    }

    @Override
    public List<String> required() {
        return List.of("consumer_group");
    }

    @Override
    public ToolOutput execute(Map<String, Object> input, Incident incident) {
        Map<Integer, Long> lag = telemetry.consumerLag((String) input.get("consumer_group"));
        StringBuilder sb = new StringBuilder();
        lag.forEach((p, l) -> sb.append("partition ").append(p).append(": lag ").append(l).append('\n'));
        return ToolOutput.trusted(sb.isEmpty() ? "Unknown consumer group." : sb.toString());
    }
}
