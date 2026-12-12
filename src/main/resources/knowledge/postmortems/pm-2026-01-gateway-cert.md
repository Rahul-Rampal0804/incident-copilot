# Postmortem 2026-01-01: API gateway outage at midnight UTC

## Summary
All external HTTPS traffic failed from 00:00 to 00:41 UTC. The wildcard certificate on the api-gateway expired. cert-manager renewal had been failing for 30 days because of a DNS-01 challenge permission error, and nobody was alerted.

## Root cause
Expired TLS certificate. Engineers first restarted the gateway and rolled back the last deploy, which did not help.

## Resolution
Fixed the DNS permissions, forced renewal, redeployed the certificate.

## Lessons
- Total failure at an exact time with `certificate_expired` errors is a certificate issue, not a code issue.
