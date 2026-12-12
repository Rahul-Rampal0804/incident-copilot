# Runbook: Database connection pool exhaustion

Services: payments, orders, any service using HikariCP / JDBC.

## Symptoms
- Errors such as `HikariPool-1 - Connection is not available, request timed out after 30000ms`.
- `SQLTransientConnectionException` in application logs.
- Metric `hikaricp.connections.pending` climbs while `hikaricp.connections.active` sits at the pool maximum.
- p99 latency rises sharply; error rate (HTTP 5xx) increases; CPU stays normal.

## Likely causes
1. A slow query holding connections (missing index, table lock, long transaction).
2. A connection leak: code path that does not close a connection or transaction on error.
3. Traffic spike exceeding pool size combined with downstream slowness.
4. Database failover or max_connections reached on the database side.

## Diagnosis steps
1. Check `hikaricp.connections.active`, `pending` and `timeout` metrics for the service.
2. Search logs for `Connection is not available` and `leak detection` warnings.
3. Check recent deploys: a new query or missing `@Transactional` boundary is a common trigger.
4. On the database, look at `pg_stat_activity` for long-running or idle-in-transaction sessions.

## Mitigation
- Short term: restart the affected pods to release leaked connections (requires approval).
- If a recent deploy introduced the leak, roll it back.
- Kill long-running idle-in-transaction sessions on the database.
- Do NOT simply raise the pool size: it moves the bottleneck to the database.

## Prevention
- Enable `leakDetectionThreshold` in HikariCP.
- Add query timeouts and alert on `hikaricp.connections.pending > 0` for 5 minutes.
