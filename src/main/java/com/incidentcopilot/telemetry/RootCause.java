package com.incidentcopilot.telemetry;

/** Closed set of root-cause categories. A closed set makes agent answers machine-gradable in the eval. */
public enum RootCause {
    DB_CONNECTION_POOL_EXHAUSTION,
    BAD_DEPLOY,
    KAFKA_CONSUMER_LAG_POISON_MESSAGE,
    KAFKA_CONSUMER_LAG_SLOW_PROCESSING,
    MEMORY_LEAK,
    TLS_CERT_EXPIRY,
    CACHE_STAMPEDE,
    DOWNSTREAM_TIMEOUT,
    DISK_FULL,
    THIRD_PARTY_RATE_LIMIT,
    DNS_FAILURE,
    UNKNOWN
}
