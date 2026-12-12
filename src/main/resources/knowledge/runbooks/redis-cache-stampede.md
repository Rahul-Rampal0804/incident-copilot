# Runbook: Cache stampede / Redis eviction storm

Services: search, catalog, any service with a Redis cache in front of a database.

## Symptoms
- Cache hit ratio drops suddenly (for example from 95% to below 40%).
- Redis `evicted_keys` spikes, or many hot keys expire at the same time.
- Database CPU and query rate jump at the same moment; service latency rises.
- Logs show many concurrent cache misses for the same key (thundering herd).

## Likely causes
1. Redis hit `maxmemory` and is evicting keys (`allkeys-lru`).
2. Many keys were written with the same TTL and expire simultaneously.
3. A cache flush or Redis failover.

## Diagnosis steps
1. Check `redis.evicted_keys`, `redis.used_memory` vs `maxmemory`, and `cache.hit_ratio`.
2. Check database query rate for the service.
3. Look for a deploy or job that flushed the cache.

## Mitigation
- Add jitter to TTLs and enable request coalescing (single-flight) for hot keys.
- Scale Redis memory or reduce cached payload size.
- Rate-limit cache rebuilds to protect the database.

## Prevention
- TTL jitter by default; probabilistic early refresh for hot keys.
