package com.incidentcopilot.incident;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Fan-out of agent steps to browsers over Server-Sent Events. */
@Component
public class IncidentEvents {

    private final Map<String, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(String incidentId, List<AgentStep> backlog) {
        SseEmitter emitter = new SseEmitter(0L);
        List<SseEmitter> list = emitters.computeIfAbsent(incidentId, k -> new CopyOnWriteArrayList<>());
        list.add(emitter);
        emitter.onCompletion(() -> list.remove(emitter));
        emitter.onTimeout(() -> list.remove(emitter));
        emitter.onError(e -> list.remove(emitter));
        for (AgentStep step : backlog) {
            send(emitter, step, list);
        }
        return emitter;
    }

    public void publish(String incidentId, AgentStep step) {
        List<SseEmitter> list = emitters.getOrDefault(incidentId, List.of());
        for (SseEmitter e : list) {
            send(e, step, list);
        }
    }

    private static void send(SseEmitter e, AgentStep step, List<SseEmitter> list) {
        try {
            e.send(SseEmitter.event().name("step").data(step));
        } catch (IOException | IllegalStateException ex) {
            list.remove(e);
        }
    }
}
