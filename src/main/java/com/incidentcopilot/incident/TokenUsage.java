package com.incidentcopilot.incident;

import com.incidentcopilot.config.CopilotProperties;

/** Running token and cost totals for one incident. Immutable; {@link #plus} returns a new value. */
public record TokenUsage(int llmCalls, long inputTokens, long outputTokens, long cacheReadTokens,
                         long cacheWriteTokens, double costUsd) {

    public static final TokenUsage ZERO = new TokenUsage(0, 0, 0, 0, 0, 0);

    public TokenUsage plus(long input, long output, long cacheRead, long cacheWrite, CopilotProperties.Pricing p) {
        double cost = (input * p.inputPerMTok() + output * p.outputPerMTok()
                + cacheRead * p.cacheReadPerMTok() + cacheWrite * p.cacheWritePerMTok()) / 1_000_000.0;
        return new TokenUsage(llmCalls + 1, inputTokens + input, outputTokens + output,
                cacheReadTokens + cacheRead, cacheWriteTokens + cacheWrite, costUsd + cost);
    }
}
