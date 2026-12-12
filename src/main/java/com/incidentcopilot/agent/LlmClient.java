package com.incidentcopilot.agent;

import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.MessageCreateParams;

/** Seam between the agent loop and the model API, so the loop can be unit-tested with scripted responses. */
public interface LlmClient {
    BetaMessage create(MessageCreateParams params);
}
