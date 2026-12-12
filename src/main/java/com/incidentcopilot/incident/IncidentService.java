package com.incidentcopilot.incident;

import com.incidentcopilot.agent.IncidentAgent;
import com.incidentcopilot.alert.Alert;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Turns alerts into incidents and runs one agent investigation per incident on a bounded worker pool.
 * Deduplicates alerts by id, so a redelivered Kafka message does not start a second investigation.
 */
@Service
public class IncidentService {

    private final IncidentRepository repository;
    private final IncidentAgent agent;
    private final IncidentEvents events;
    private final ExecutorService workers = Executors.newFixedThreadPool(4);
    private final AtomicInteger sequence = new AtomicInteger(1000);

    public IncidentService(IncidentRepository repository, IncidentAgent agent, IncidentEvents events) {
        this.repository = repository;
        this.agent = agent;
        this.events = events;
    }

    public synchronized Incident open(Alert alert) {
        var existing = repository.all().stream().filter(i -> i.alert().id().equals(alert.id())).findFirst();
        if (existing.isPresent()) {
            return existing.get(); // idempotent consumer
        }
        String id = "INC-" + sequence.incrementAndGet();
        Incident incident = new Incident(id, alert, step -> events.publish(id, step));
        repository.save(incident);
        incident.addStep(StepType.ALERT, alert.severity() + " " + alert.title(), alert.description());
        return incident;
    }

    /** Open and investigate asynchronously. */
    public Incident handle(Alert alert) {
        Incident incident = open(alert);
        if (incident.status() == IncidentStatus.OPEN) {
            workers.submit(() -> agent.investigate(incident));
        }
        return incident;
    }

    /** Open and investigate on the calling thread; used by the eval runner. */
    public Incident handleSync(Alert alert) throws Exception {
        Incident incident = open(alert);
        Future<?> f = workers.submit(() -> agent.investigate(incident));
        f.get();
        return incident;
    }

    @PreDestroy
    void shutdown() {
        workers.shutdownNow();
    }
}
