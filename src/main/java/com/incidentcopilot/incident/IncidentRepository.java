package com.incidentcopilot.incident;

import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory incident store. A JPA/JDBC implementation would slot in behind the same methods. */
@Component
public class IncidentRepository {

    private final Map<String, Incident> incidents = new ConcurrentHashMap<>();

    public void save(Incident incident) {
        incidents.put(incident.id(), incident);
    }

    public Optional<Incident> find(String id) {
        return Optional.ofNullable(incidents.get(id));
    }

    public List<Incident> all() {
        return incidents.values().stream().sorted(Comparator.comparing(Incident::openedAt).reversed()).toList();
    }

    public Optional<Incident> findByActionId(String actionId) {
        return incidents.values().stream().filter(i -> i.actions().containsKey(actionId)).findFirst();
    }
}
