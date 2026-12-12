# Runbook: Disk full / no space left on device

## Symptoms
- `java.io.IOException: No space left on device`, failed log writes, database refusing writes.
- Metric `disk.free` below 5%.

## Diagnosis steps
1. Check which volume is full and the growth rate.
2. Look for runaway log files, heap dumps or temp files.

## Mitigation
- Delete or archive old logs and heap dumps; expand the volume.
- Fix log rotation configuration.
