# Runbook: JVM memory leak and OutOfMemoryError

Services: any JVM service.

## Symptoms
- Heap usage after each full GC keeps rising (a saw-tooth pattern with a rising floor).
- GC pause time and GC frequency increase; CPU spent in GC goes above 20%.
- Eventually `java.lang.OutOfMemoryError: Java heap space` and container restarts (OOMKilled, exit code 137).
- Latency degrades gradually over hours, then pods crash and recover, then repeat.

## Likely causes
1. Unbounded in-memory cache or map (for example a static `HashMap` used as a cache without eviction).
2. Listeners or ThreadLocals that are never removed.
3. Large result sets loaded fully into memory.

## Diagnosis steps
1. Check `jvm.memory.used` (heap) and `jvm.gc.pause` metrics over the last 24 hours.
2. Correlate the start of the trend with deploys.
3. Capture a heap dump (`jcmd <pid> GC.heap_dump`) before restarting, and look for the dominator tree.

## Mitigation
- Restart pods to restore service (requires approval); this only buys time.
- Roll back the deploy that introduced the leak if one is identified.
- Raise memory limits only as a temporary measure.

## Prevention
- Use bounded caches (Caffeine with maximumSize and expireAfterWrite).
- Alert on post-GC heap occupancy trend.
