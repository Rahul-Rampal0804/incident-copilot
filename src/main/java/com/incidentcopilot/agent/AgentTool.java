package com.incidentcopilot.agent;

import com.incidentcopilot.incident.Incident;

import java.util.List;
import java.util.Map;

/**
 * A capability the model can call. The JSON schema is sent to the model with {@code strict: true}, so the
 * arguments it produces are guaranteed to match; we still validate before executing (defence in depth).
 */
public interface AgentTool {

    String name();

    /** Written for the model: what the tool does, when to use it, and what it returns. */
    String description();

    /** JSON-schema "properties" object. */
    Map<String, Object> properties();

    List<String> required();

    ToolOutput execute(Map<String, Object> input, Incident incident);

    static Map<String, Object> string(String description) {
        return Map.of("type", "string", "description", description);
    }

    static Map<String, Object> integer(String description) {
        return Map.of("type", "integer", "description", description);
    }

    static Map<String, Object> number(String description) {
        return Map.of("type", "number", "description", description);
    }

    static Map<String, Object> enumOf(String description, List<String> values) {
        return Map.of("type", "string", "description", description, "enum", values);
    }

    static Map<String, Object> stringArray(String description) {
        return Map.of("type", "array", "description", description, "items", Map.of("type", "string"));
    }
}
