package com.incidentcopilot.incident;

import com.incidentcopilot.telemetry.RootCause;

import java.util.List;

public record Diagnosis(RootCause rootCause, double confidence, String summary, List<String> evidence,
                        List<String> runbooksCited, String recommendedAction) {
}
