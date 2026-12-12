# Postmortem 2025-09-21: Inventory stock counts stale for 3 hours

## Summary
The inventory consumer group stopped making progress on partition 3 of `order-events`. A producer bug published an event with a malformed `quantity` field ("12 units"). The consumer threw `RecordDeserializationException` and retried the same offset indefinitely. Lag on partition 3 reached 410,000 records.

## Root cause
Poison message with no dead-letter topic configured. Restarting the consumers (twice) did not help because they resumed at the same offset.

## Resolution
Skipped the offset manually, then deployed a `DefaultErrorHandler` with `DeadLetterPublishingRecoverer` and 3 retries.

## Lessons
- Lag on a single partition is the signature of a poison message.
