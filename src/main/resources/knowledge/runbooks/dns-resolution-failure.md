# Runbook: DNS resolution failures

## Symptoms
- `UnknownHostException`, `java.net.UnknownHostException: <name>: Name or service not known`, `NXDOMAIN`.
- Failures across many services that call the same hostname.

## Diagnosis steps
1. Resolve the hostname from inside a pod (`nslookup`, `dig`).
2. Check CoreDNS pods and their error logs; check recent DNS record changes.

## Mitigation
- Restore the DNS record or roll back the DNS change; scale CoreDNS.
- JVM DNS cache (`networkaddress.cache.ttl`) may keep stale entries: restart may be needed after the fix.
