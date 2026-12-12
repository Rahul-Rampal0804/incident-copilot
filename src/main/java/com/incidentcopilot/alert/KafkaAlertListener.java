package com.incidentcopilot.alert;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.incidentcopilot.incident.IncidentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumes alerts from Kafka. Handing off to {@link IncidentService#handle} is fast (the agent runs on a worker
 * pool), so the consumer never blocks long enough to exceed max.poll.interval.ms. Malformed records are logged
 * and skipped instead of retried forever: exactly the poison-message failure mode from our own runbook.
 */
@Component
@ConditionalOnProperty(name = "copilot.alerts.transport", havingValue = "kafka")
public class KafkaAlertListener {

    private static final Logger log = LoggerFactory.getLogger(KafkaAlertListener.class);

    private final IncidentService incidents;
    private final ObjectMapper json;

    public KafkaAlertListener(IncidentService incidents, ObjectMapper json) {
        this.incidents = incidents;
        this.json = json;
    }

    @KafkaListener(topics = "${copilot.alerts.topic}")
    public void onAlert(String payload) {
        Alert alert;
        try {
            alert = json.readValue(payload, Alert.class);
        } catch (Exception e) {
            log.warn("Skipping malformed alert record: {}", e.getMessage());
            return;
        }
        incidents.handle(alert);
    }
}
