package com.incidentcopilot.telemetry;

import java.util.function.Consumer;

/**
 * A reproducible failure. {@code expectedRootCause}, {@code expectedRunbook} and {@code correctFix} are the
 * ground truth the agent eval grades against; the agent never sees them.
 */
public record Scenario(
        String id,
        String service,
        String severity,
        String alertTitle,
        String alertDescription,
        RootCause expectedRootCause,
        String expectedRunbook,
        RemediationType correctFix,
        Consumer<TelemetryStore> inject,
        Consumer<TelemetryStore> recover) {
}
