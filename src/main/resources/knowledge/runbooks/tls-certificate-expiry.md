# Runbook: TLS certificate expired or about to expire

Services: api-gateway, ingress, any service calling HTTPS endpoints.

## Symptoms
- Clients fail with `PKIX path validation failed`, `CertificateExpiredException`, `SSLHandshakeException: certificate_expired` or `x509: certificate has expired`.
- Sudden, total failure of HTTPS traffic at a precise time (often midnight UTC), with no deploy.
- Browser shows `NET::ERR_CERT_DATE_INVALID`.

## Diagnosis steps
1. Check the certificate validity: `openssl s_client -connect host:443 | openssl x509 -noout -dates`.
2. Check the `tls.cert.days_remaining` metric for the gateway.
3. Check whether the cert-manager renewal job failed (look for ACME challenge errors).

## Mitigation
- Renew and redeploy the certificate; trigger cert-manager renewal manually.
- Restarting or rolling back services does not help: the certificate itself is invalid.

## Prevention
- Alert when `tls.cert.days_remaining < 14`.
- Monitor cert-manager renewal failures.
