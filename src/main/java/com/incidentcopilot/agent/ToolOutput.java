package com.incidentcopilot.agent;

/**
 * Result of running a tool. {@code untrusted} marks output that contains text an attacker could influence
 * (log lines, deploy messages); the registry wraps it in data delimiters and scans it for injection.
 */
public record ToolOutput(String content, boolean isError, boolean untrusted) {

    public static ToolOutput trusted(String content) {
        return new ToolOutput(content, false, false);
    }

    public static ToolOutput untrusted(String content) {
        return new ToolOutput(content, false, true);
    }

    public static ToolOutput error(String message) {
        return new ToolOutput(message, true, false);
    }
}
