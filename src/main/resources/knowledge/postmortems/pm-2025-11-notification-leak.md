# Postmortem 2025-11-08: Notification service crash loop (OOMKilled)

## Summary
Notification pods were OOMKilled every ~3 hours for two days. Release 2.8.0 added a template cache implemented as a static `ConcurrentHashMap` keyed by user id with no eviction.

## Root cause
Memory leak from an unbounded cache. Post-GC heap grew steadily until `OutOfMemoryError: Java heap space`.

## Resolution
Replaced the map with a Caffeine cache (maximumSize 10,000, expireAfterWrite 10 minutes). Rolled back 2.8.0 as immediate mitigation.

## Lessons
- A rising GC floor plus crash-and-recover cycles indicates a leak, not load.
