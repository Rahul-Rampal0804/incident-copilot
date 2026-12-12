package com.incidentcopilot.api;

import com.incidentcopilot.incident.IncidentEvents;
import com.incidentcopilot.incident.IncidentRepository;
import com.incidentcopilot.incident.IncidentView;
import com.incidentcopilot.incident.PendingAction;
import com.incidentcopilot.incident.RemediationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/api")
public class IncidentController {

    private final IncidentRepository repository;
    private final IncidentEvents events;
    private final RemediationService remediation;

    public IncidentController(IncidentRepository repository, IncidentEvents events, RemediationService remediation) {
        this.repository = repository;
        this.events = events;
        this.remediation = remediation;
    }

    @GetMapping("/incidents")
    public List<IncidentView> list() {
        return repository.all().stream().map(i -> IncidentView.of(i, false)).toList();
    }

    @GetMapping("/incidents/{id}")
    public ResponseEntity<IncidentView> get(@PathVariable String id) {
        return repository.find(id).map(i -> ResponseEntity.ok(IncidentView.of(i, true)))
                .orElse(ResponseEntity.notFound().build());
    }

    /** Live agent steps (Server-Sent Events). Replays steps so far, then streams new ones. */
    @GetMapping(path = "/incidents/{id}/stream", produces = "text/event-stream")
    public ResponseEntity<SseEmitter> stream(@PathVariable String id) {
        return repository.find(id).map(i -> ResponseEntity.ok(events.subscribe(id, i.steps())))
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/actions/{actionId}/approve")
    public PendingAction approve(@PathVariable String actionId, @RequestParam(defaultValue = "on-call") String by) {
        return remediation.approve(actionId, by);
    }

    @PostMapping("/actions/{actionId}/reject")
    public PendingAction reject(@PathVariable String actionId, @RequestParam(defaultValue = "on-call") String by) {
        return remediation.reject(actionId, by);
    }
}
