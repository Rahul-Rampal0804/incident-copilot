package com.incidentcopilot.api;

import com.incidentcopilot.alert.Alert;
import com.incidentcopilot.alert.AlertPublisher;
import com.incidentcopilot.telemetry.Scenario;
import com.incidentcopilot.telemetry.ScenarioCatalog;
import com.incidentcopilot.telemetry.TelemetryStore;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Break the simulated environment on purpose and fire the matching alert. */
@RestController
@RequestMapping("/api/simulate")
public class SimulationController {

    private final ScenarioCatalog scenarios;
    private final TelemetryStore telemetry;
    private final AlertPublisher alerts;
    private final DemoLimiter limiter;

    public SimulationController(ScenarioCatalog scenarios, TelemetryStore telemetry, AlertPublisher alerts,
                                DemoLimiter limiter) {
        this.scenarios = scenarios;
        this.telemetry = telemetry;
        this.alerts = alerts;
        this.limiter = limiter;
    }

    @GetMapping("/scenarios")
    public List<Map<String, String>> list() {
        return scenarios.all().stream()
                .map(s -> Map.of("id", s.id(), "service", s.service(), "severity", s.severity(), "title", s.alertTitle()))
                .toList();
    }

    @PostMapping("/{scenarioId}")
    public ResponseEntity<Alert> fire(@PathVariable String scenarioId) {
        return scenarios.find(scenarioId).map(s -> ResponseEntity.ok(fire(s))).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/reset")
    public Map<String, String> reset() {
        telemetry.reset();
        return Map.of("status", "telemetry reset to healthy baseline");
    }

    private Alert fire(Scenario s) {
        limiter.acquire();
        s.inject().accept(telemetry);
        Alert alert = toAlert(s);
        alerts.publish(alert);
        return alert;
    }

    public static Alert toAlert(Scenario s) {
        return new Alert("alrt-" + UUID.randomUUID().toString().substring(0, 8), s.service(), s.severity(),
                s.alertTitle(), s.alertDescription(), s.id(), Instant.now());
    }
}
