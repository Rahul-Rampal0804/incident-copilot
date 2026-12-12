# Runbook: Regression after a deploy (rollback procedure)

Services: all services deployed through the CD pipeline.

## Symptoms
- Error rate or latency changes within minutes of a deployment.
- New exception types appear that were not present before the release, for example `NullPointerException`, `ClassCastException`, or serialization errors.
- Only pods running the new version are affected during a canary or rolling update.

## Diagnosis steps
1. List recent deploys for the service and compare the deploy time with the start of the alert.
2. Diff error signatures before and after the deploy: new stack traces point to the change.
3. Read the change summary of the release: config changes and feature flags are frequent culprits.
4. Confirm that dependencies (database, Kafka, downstream APIs) are healthy, to rule out coincidence.

## Mitigation
- Roll back to the last known good version (requires approval). Rollback is preferred over a forward fix during an active incident.
- If the change was behind a feature flag, disable the flag instead.
- After rollback, confirm error rate returns to baseline within 10 minutes.

## Prevention
- Canary deploys with automatic rollback on error-rate SLO burn.
- Contract tests for API and event schemas.
