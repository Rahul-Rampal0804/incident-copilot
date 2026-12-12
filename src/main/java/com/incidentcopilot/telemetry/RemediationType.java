package com.incidentcopilot.telemetry;

public enum RemediationType {
    RESTART_SERVICE,
    ROLLBACK_DEPLOY,
    SCALE_UP,
    SKIP_POISON_MESSAGE_TO_DLT,
    RENEW_CERTIFICATE
}
