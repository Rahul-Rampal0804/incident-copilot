package com.incidentcopilot.alert;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.incidentcopilot.config.CopilotProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** Publishes alerts to Kafka, keyed by service so all alerts of one service keep their order on one partition. */
@Component
@ConditionalOnProperty(name = "copilot.alerts.transport", havingValue = "kafka")
public class KafkaAlertPublisher implements AlertPublisher {

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final String topic;

    public KafkaAlertPublisher(KafkaTemplate<String, String> kafka, ObjectMapper json, CopilotProperties props) {
        this.kafka = kafka;
        this.json = json;
        this.topic = props.alerts().topic();
    }

    @Override
    public void publish(Alert alert) {
        try {
            kafka.send(topic, alert.service(), json.writeValueAsString(alert));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
