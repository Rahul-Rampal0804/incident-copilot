package com.incidentcopilot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * All tunables in one place, bound from the {@code copilot.*} keys in application.yml.
 */
@ConfigurationProperties(prefix = "copilot")
public record CopilotProperties(
        @DefaultValue Llm llm,
        @DefaultValue Agent agent,
        @DefaultValue Retrieval retrieval,
        @DefaultValue Pricing pricing,
        @DefaultValue Alerts alerts,
        @DefaultValue("memory") String vectorStore) {

    /**
     * Which model API the agent talks to.
     * anthropic (default): Claude via the official SDK, uses agent.model.
     * openai-compatible: any Chat Completions server (Groq, Gemini, Ollama...), uses llm.model and llm.base-url.
     */
    public record Llm(
            @DefaultValue("anthropic") String provider,
            @DefaultValue("") String baseUrl,
            /* Name of the environment variable holding the key (never the key itself). Empty for Ollama. */
            @DefaultValue("") String apiKeyEnv,
            @DefaultValue("") String model,
            @DefaultValue("4096") long maxOutputTokens) {
    }

    public record Agent(
            @DefaultValue("claude-opus-5-5") String model,
            /* low | medium | high | xhigh | max. Opus 5.5 defaults to medium; we set it explicitly. */
            @DefaultValue("medium") String effort,
            @DefaultValue("16000") long maxTokens,
            /* Hard cap on model round-trips per incident: the agent's circuit breaker. */
            @DefaultValue("12") int maxSteps,
            /* Server-side refusal fallback (beta). */
            @DefaultValue("true") boolean fallbacksEnabled) {
    }

    public record Retrieval(
            @DefaultValue("5") int topK,
            /* Reciprocal Rank Fusion constant. 60 is the value from the original RRF paper. */
            @DefaultValue("60") int rrfK,
            @DefaultValue("1200") int chunkMaxChars,
            @DefaultValue("150") int chunkOverlapChars) {
    }

    /** USD per million tokens. */
    public record Pricing(
            @DefaultValue("4.00") double inputPerMTok,
            @DefaultValue("20.00") double outputPerMTok,
            @DefaultValue("5.00") double cacheWritePerMTok,
            @DefaultValue("0.20") double cacheReadPerMTok) {
    }

    /** inprocess (default, no infra) or kafka. */
    public record Alerts(@DefaultValue("inprocess") String transport,
                         @DefaultValue("incident-alerts") String topic) {
    }
}
