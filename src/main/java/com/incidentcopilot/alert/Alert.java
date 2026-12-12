package com.incidentcopilot.alert;

import java.time.Instant;

/** An alert as it arrives from monitoring (Prometheus Alertmanager, Datadog, ...) over Kafka. */
public record Alert(String id, String service, String severity, String title, String description,
                    String scenarioId, Instant firedAt) {
}
