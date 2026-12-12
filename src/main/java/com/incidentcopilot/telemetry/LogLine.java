package com.incidentcopilot.telemetry;

import java.time.Instant;

public record LogLine(Instant timestamp, String service, String level, String message) {
}
