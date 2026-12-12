# Runbook: Kafka consumer lag growing

Services: inventory, notification, analytics and any Kafka consumer group.

## Symptoms
- Consumer group lag (`records-lag-max`) grows continuously on one or more partitions.
- Downstream data is stale: stock counts, emails or dashboards are minutes behind.
- Logs show repeated processing failures of the same offset, or frequent consumer group rebalances.

## Likely causes
1. Poison message: one record fails deserialization or processing and is retried forever, blocking the partition.
2. Slow processing: a downstream call (database, HTTP) inside the consumer became slow.
3. Rebalance storm: `max.poll.interval.ms` exceeded because batches take too long, so consumers keep getting kicked out.
4. Not enough consumers for the partition count after a traffic increase.

## Diagnosis steps
1. Check lag per partition. Lag on a single partition suggests a poison message; lag on all partitions suggests slowness or under-provisioning.
2. Search consumer logs for `DeserializationException`, `RecordDeserializationException` or the same offset repeated.
3. Look for `Member ... leaving group` / rebalance messages.
4. Check processing latency metrics of downstream dependencies.

## Mitigation
- Poison message: route the record to the dead-letter topic (DLT) and skip the offset; configure a `DefaultErrorHandler` with a `DeadLetterPublishingRecoverer`.
- Slowness: scale consumers up to the partition count, or reduce `max.poll.records`.
- Restarting the consumer does not fix a poison message: it will fail on the same offset again.

## Prevention
- Always configure a DLT and bounded retries for consumers.
- Alert on lag growth rate, not only absolute lag.
