package com.incidentcopilot.agent;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Official Anthropic Java SDK. Credentials come from the environment (ANTHROPIC_API_KEY, or a profile from
 * `ant auth login`). The client is created on first use so the app starts, and the RAG/eval endpoints work,
 * without credentials. The SDK retries 429/5xx with backoff (2 retries by default).
 */
@Component
@ConditionalOnProperty(name = "copilot.llm.provider", havingValue = "anthropic", matchIfMissing = true)
public class AnthropicLlmClient implements LlmClient {

    private volatile AnthropicClient client;

    @Override
    public BetaMessage create(MessageCreateParams params) {
        return client().beta().messages().create(params);
    }

    private AnthropicClient client() {
        if (client == null) {
            synchronized (this) {
                if (client == null) {
                    client = AnthropicOkHttpClient.fromEnv();
                }
            }
        }
        return client;
    }
}
