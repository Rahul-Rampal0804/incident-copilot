# Postmortem 2025-06-02: Checkout errors after release with missing config

## Summary
Release checkout 7.3.0 read a new config key `promo.engine.url` that was missing in production. Every request with a promo code threw `NullPointerException` in `PromoClient.<init>`. 31% of checkouts failed for 22 minutes.

## Root cause
Bad deploy: new mandatory config not provisioned in production; no startup validation.

## Resolution
Rolled back to 7.2.4. Added `@Validated` configuration properties so the app fails fast at startup.

## Lessons
- Error signature that appears exactly at deploy time = roll back first, investigate second.
