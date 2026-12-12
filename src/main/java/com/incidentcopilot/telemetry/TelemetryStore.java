package com.incidentcopilot.telemetry;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A simulated production environment: logs, metrics, deploy history and Kafka consumer lag for six
 * microservices. In a real deployment these methods would call Splunk/Loki, Prometheus, the CD system and
 * the Kafka AdminClient; the agent's tools only see this class, so swapping them is a local change.
 */
@Component
public class TelemetryStore {

    public static final List<String> SERVICES =
            List.of("api-gateway", "checkout", "payments", "inventory", "notification", "search");

    private final List<LogLine> logs = new CopyOnWriteArrayList<>();
    private final List<Deploy> deploys = new CopyOnWriteArrayList<>();
    private final Map<String, Map<String, Double>> metrics = new ConcurrentHashMap<>();
    private final Map<String, Map<Integer, Long>> consumerLag = new ConcurrentHashMap<>();

    public TelemetryStore() {
        reset();
    }

    /** Healthy baseline: background noise logs, normal metrics, deploys from days ago. */
    public synchronized void reset() {
        logs.clear();
        deploys.clear();
        metrics.clear();
        consumerLag.clear();
        Instant now = Instant.now();
        for (String s : SERVICES) {
            Map<String, Double> m = new ConcurrentHashMap<>();
            m.put("http.error_rate_5xx", 0.002);
            m.put("http.latency_p99_ms", 180.0);
            m.put("cpu.utilization", 0.32);
            m.put("jvm.heap_used_after_gc_ratio", 0.41);
            m.put("pod.restarts_last_24h", 0.0);
            metrics.put(s, m);
            for (int i = 1; i <= 6; i++) {
                logs.add(new LogLine(now.minus(Duration.ofMinutes(i * 7L)), s, "INFO",
                        "Health check OK; request throughput nominal"));
            }
            logs.add(new LogLine(now.minus(Duration.ofMinutes(33)), s, "WARN",
                    "Slow request detected: GET /internal/status took 812ms"));
            deploys.add(new Deploy(s, "baseline", now.minus(Duration.ofDays(4 + SERVICES.indexOf(s))),
                    "ci-bot", "Routine dependency updates"));
        }
        metrics.get("payments").put("hikaricp.connections.active", 6.0);
        metrics.get("payments").put("hikaricp.connections.max", 20.0);
        metrics.get("payments").put("hikaricp.connections.pending", 0.0);
        metrics.get("search").put("cache.hit_ratio", 0.95);
        metrics.get("search").put("redis.evicted_keys_per_min", 0.0);
        metrics.get("api-gateway").put("tls.cert.days_remaining", 61.0);
        for (String group : List.of("inventory-order-events", "notification-email-events")) {
            Map<Integer, Long> lag = new ConcurrentHashMap<>();
            for (int p = 0; p < 6; p++) lag.put(p, 12L);
            consumerLag.put(group, lag);
        }
    }

    // ---- write side (used by scenarios and the remediation executor) ----

    public void log(String service, String level, String message, Duration ago) {
        logs.add(new LogLine(Instant.now().minus(ago), service, level, message));
    }

    public void deploy(String service, String version, Duration ago, String author, String summary) {
        deploys.add(new Deploy(service, version, Instant.now().minus(ago), author, summary));
    }

    public void setMetric(String service, String name, double value) {
        metrics.computeIfAbsent(service, k -> new ConcurrentHashMap<>()).put(name, value);
    }

    public void setLag(String group, int partition, long lag) {
        consumerLag.computeIfAbsent(group, k -> new ConcurrentHashMap<>()).put(partition, lag);
    }

    // ---- read side (used by agent tools) ----

    public List<LogLine> searchLogs(String service, String minLevel, String contains, int limit) {
        int min = levelRank(minLevel);
        String needle = contains == null ? "" : contains.toLowerCase(Locale.ROOT);
        return logs.stream()
                .filter(l -> l.service().equals(service))
                .filter(l -> levelRank(l.level()) >= min)
                .filter(l -> needle.isBlank() || l.message().toLowerCase(Locale.ROOT).contains(needle))
                .sorted(Comparator.comparing(LogLine::timestamp).reversed())
                .limit(limit)
                .toList();
    }

    public Map<String, Double> metrics(String service) {
        return new TreeMap<>(metrics.getOrDefault(service, Map.of()));
    }

    public List<Deploy> recentDeploys(String service, int hours) {
        Instant since = Instant.now().minus(Duration.ofHours(hours));
        return deploys.stream()
                .filter(d -> service.equals("*") || d.service().equals(service))
                .filter(d -> d.deployedAt().isAfter(since))
                .sorted(Comparator.comparing(Deploy::deployedAt).reversed())
                .toList();
    }

    public Map<Integer, Long> consumerLag(String group) {
        return new TreeMap<>(consumerLag.getOrDefault(group, Map.of()));
    }

    public List<String> consumerGroups() {
        return new ArrayList<>(new TreeMap<>(consumerLag).keySet());
    }

    private static int levelRank(String level) {
        return switch (level == null ? "INFO" : level.toUpperCase(Locale.ROOT)) {
            case "DEBUG" -> 0;
            case "WARN" -> 2;
            case "ERROR" -> 3;
            default -> 1;
        };
    }
}
