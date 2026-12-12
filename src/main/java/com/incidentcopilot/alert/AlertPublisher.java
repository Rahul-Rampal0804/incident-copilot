package com.incidentcopilot.alert;

/** Where alerts enter the system. In-process by default; Kafka with the "infra" profile. */
public interface AlertPublisher {
    void publish(Alert alert);
}
