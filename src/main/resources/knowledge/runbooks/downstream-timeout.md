# Runbook: Downstream dependency timeouts and latency

Services: any service calling another HTTP or gRPC service.

## Symptoms
- `SocketTimeoutException`, `ReadTimeoutException`, `DEADLINE_EXCEEDED` in logs.
- Circuit breaker state changes to OPEN (Resilience4j `CallNotPermittedException`).
- Thread pools or connection pools to the downstream are saturated.
- Our own latency rises even though our CPU and memory are normal.

## Diagnosis steps
1. Identify which downstream is slow from client metrics (`http.client.requests` by target).
2. Check the downstream service's own alerts and recent deploys.
3. Verify timeouts and retries: retries without backoff multiply load (retry storm).

## Mitigation
- Make sure the circuit breaker is open and fallbacks are served.
- Reduce retries, add exponential backoff with jitter.
- Escalate to the downstream owning team.
