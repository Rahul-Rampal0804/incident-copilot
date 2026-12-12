package com.incidentcopilot.telemetry;

import java.time.Instant;

public record Deploy(String service, String version, Instant deployedAt, String author, String changeSummary) {
}
