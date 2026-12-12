# Postmortem 2025-03-14: Payments checkout failures from connection leak

## Summary
For 47 minutes, 18% of payment authorizations failed. The payments service exhausted its HikariCP pool (max 20) after release 4.12.0 introduced a refund code path that opened a transaction and returned early on a validation error without closing it.

## Detection
Alert: payments 5xx rate above 5%. Logs showed `HikariPool-1 - Connection is not available, request timed out after 30000ms`.

## Root cause
Connection leak in `RefundService.validateAndRefund`: early return inside a manually managed transaction.

## Resolution
Rolled back to 4.11.3; pool recovered within 2 minutes. Fix shipped in 4.12.1 using `@Transactional`.

## Lessons
- Enable Hikari leak detection in all environments.
- Restarting pods helped for ~10 minutes each time, which delayed finding the real cause. Check deploys first.
