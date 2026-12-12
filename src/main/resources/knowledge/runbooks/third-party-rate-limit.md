# Runbook: Third-party API rate limiting (HTTP 429)

Services: notification (email/SMS providers), payments (card processor).

## Symptoms
- Responses `429 Too Many Requests` from an external provider; `Retry-After` headers present.
- Messages queue up; sends are delayed.

## Diagnosis steps
1. Check the provider's quota dashboard and our request rate.
2. Look for a batch job or retry loop that increased traffic.

## Mitigation
- Honour `Retry-After`, add client-side rate limiting (token bucket).
- Request a quota increase from the provider.
