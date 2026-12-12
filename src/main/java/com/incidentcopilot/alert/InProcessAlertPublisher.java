package com.incidentcopilot.alert;

import com.incidentcopilot.incident.IncidentService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "copilot.alerts.transport", havingValue = "inprocess", matchIfMissing = true)
public class InProcessAlertPublisher implements AlertPublisher {

    private final IncidentService incidents;

    public InProcessAlertPublisher(IncidentService incidents) {
        this.incidents = incidents;
    }

    @Override
    public void publish(Alert alert) {
        incidents.handle(alert);
    }
}
