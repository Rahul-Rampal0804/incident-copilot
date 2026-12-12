package com.incidentcopilot.agent;

import com.anthropic.core.ObjectMappers;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.incidentcopilot.config.CopilotProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

/**
 * Runs the agent on any server that speaks the OpenAI-style Chat Completions API: free tiers such as Groq and
 * Google Gemini, or a local Ollama. The agent loop is written against the Anthropic message format; this adapter
 * translates each request into the chat-completions format and each reply back, so {@link IncidentAgent} is
 * unchanged whichever model runs it.
 *
 * <pre>
 *   Anthropic format                         Chat Completions format
 *   system                                -> {"role":"system"}
 *   assistant: text + tool_use blocks     -> {"role":"assistant", "content", "tool_calls":[...]}
 *   user: tool_result blocks              -> one {"role":"tool", "tool_call_id"} message per result
 *   tools: name/description/input_schema  -> {"type":"function","function":{name, description, parameters}}
 *   finish_reason tool_calls/length/stop  <- stop_reason tool_use/max_tokens/end_turn
 * </pre>
 *
 * Anthropic-only request features (adaptive thinking, prompt caching, refusal fallbacks) are simply not sent.
 */
@Component
@ConditionalOnProperty(name = "copilot.llm.provider", havingValue = "openai-compatible")
public class OpenAiCompatibleLlmClient implements LlmClient {

    private static final int MAX_ATTEMPTS = 4;

    private final ObjectMapper json = ObjectMappers.jsonMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final CopilotProperties.Llm cfg;

    public OpenAiCompatibleLlmClient(CopilotProperties props) {
        this.cfg = props.llm();
    }

    @Override
    public BetaMessage create(MessageCreateParams params) {
        ObjectNode request = toChatRequest(params);
        JsonNode response = send(request);
        return toBetaMessage(response);
    }

    // ------------------------------------------------------------------ request

    ObjectNode toChatRequest(MessageCreateParams params) {
        JsonNode body = json.valueToTree(params._body());
        ObjectNode req = json.createObjectNode();
        req.put("model", cfg.model());
        req.put("max_tokens", Math.min(body.path("max_tokens").asLong(4096), cfg.maxOutputTokens()));
        ArrayNode messages = req.putArray("messages");

        JsonNode system = body.path("system");
        if (system.isTextual()) {
            messages.addObject().put("role", "system").put("content", system.asText());
        } else if (system.isArray()) {
            messages.addObject().put("role", "system").put("content", joinText(system));
        }

        for (JsonNode m : body.path("messages")) {
            String role = m.path("role").asText();
            JsonNode content = m.path("content");
            if (content.isTextual()) {
                messages.addObject().put("role", role).put("content", content.asText());
                continue;
            }
            if ("assistant".equals(role)) {
                messages.add(assistantMessage(content));
            } else {
                addUserBlocks(messages, content);
            }
        }

        JsonNode tools = body.path("tools");
        if (tools.isArray() && !tools.isEmpty()) {
            ArrayNode out = req.putArray("tools");
            for (JsonNode t : tools) {
                ObjectNode fn = out.addObject().put("type", "function").putObject("function");
                fn.put("name", t.path("name").asText());
                fn.put("description", t.path("description").asText());
                ObjectNode schema = t.path("input_schema").deepCopy();
                // Some providers (Gemini) reject this keyword; arguments are validated locally by ToolRegistry anyway.
                schema.remove("additionalProperties");
                fn.set("parameters", schema);
            }
            req.put("tool_choice", "auto");
        }
        return req;
    }

    private ObjectNode assistantMessage(JsonNode blocks) {
        ObjectNode msg = json.createObjectNode().put("role", "assistant");
        StringBuilder text = new StringBuilder();
        ArrayNode calls = json.createArrayNode();
        for (JsonNode b : blocks) {
            switch (b.path("type").asText()) {
                case "text" -> text.append(b.path("text").asText());
                case "tool_use" -> {
                    ObjectNode call = calls.addObject();
                    call.put("id", b.path("id").asText());
                    call.put("type", "function");
                    ObjectNode fn = call.putObject("function");
                    fn.put("name", b.path("name").asText());
                    fn.put("arguments", b.path("input").toString());
                }
                default -> { } // thinking and other Anthropic-only blocks are dropped
            }
        }
        if (text.isEmpty()) {
            msg.putNull("content");
        } else {
            msg.put("content", text.toString());
        }
        if (!calls.isEmpty()) {
            msg.set("tool_calls", calls);
        }
        return msg;
    }

    private void addUserBlocks(ArrayNode messages, JsonNode blocks) {
        StringBuilder text = new StringBuilder();
        for (JsonNode b : blocks) {
            switch (b.path("type").asText()) {
                case "tool_result" -> {
                    JsonNode c = b.path("content");
                    String result = c.isTextual() ? c.asText() : joinText(c);
                    if (b.path("is_error").asBoolean(false)) {
                        result = "ERROR: " + result;
                    }
                    messages.addObject().put("role", "tool")
                            .put("tool_call_id", b.path("tool_use_id").asText())
                            .put("content", result);
                }
                case "text" -> text.append(b.path("text").asText()).append('\n');
                default -> { }
            }
        }
        if (!text.isEmpty()) {
            messages.addObject().put("role", "user").put("content", text.toString().strip());
        }
    }

    private static String joinText(JsonNode blocks) {
        StringBuilder sb = new StringBuilder();
        for (JsonNode b : blocks) {
            if (b.has("text")) sb.append(b.path("text").asText()).append('\n');
        }
        return sb.toString().strip();
    }

    // ------------------------------------------------------------------ transport

    private JsonNode send(ObjectNode request) {
        String apiKey = cfg.apiKeyEnv().isBlank() ? "" : System.getenv(cfg.apiKeyEnv());
        if (!cfg.apiKeyEnv().isBlank() && (apiKey == null || apiKey.isBlank())) {
            throw new IllegalStateException("Environment variable " + cfg.apiKeyEnv() + " is not set");
        }
        String url = cfg.baseUrl().replaceAll("/+$", "") + "/chat/completions";
        for (int attempt = 1; ; attempt++) {
            try {
                HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(180))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(request)));
                if (apiKey != null && !apiKey.isBlank()) {
                    b.header("Authorization", "Bearer " + apiKey);
                }
                HttpResponse<String> resp = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
                int status = resp.statusCode();
                if (status == 200) {
                    return json.readTree(resp.body());
                }
                boolean retryable = status == 429 || status >= 500;
                if (!retryable || attempt == MAX_ATTEMPTS) {
                    throw new IllegalStateException("LLM provider returned HTTP " + status + ": " + abbreviate(resp.body()));
                }
                sleep(retryDelay(resp, attempt));
            } catch (IOException e) {
                if (attempt == MAX_ATTEMPTS) {
                    throw new IllegalStateException("Cannot reach LLM provider at " + url + ": " + e.getMessage(), e);
                }
                sleep(Duration.ofSeconds(2L * attempt));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted", e);
            }
        }
    }

    /** Honour Retry-After when the provider sends it (free tiers rate-limit hard); otherwise exponential backoff. */
    private static Duration retryDelay(HttpResponse<String> resp, int attempt) {
        return resp.headers().firstValue("retry-after")
                .flatMap(v -> {
                    try {
                        return java.util.Optional.of(Duration.ofMillis((long) (Double.parseDouble(v) * 1000)));
                    } catch (NumberFormatException e) {
                        return java.util.Optional.empty();
                    }
                })
                .map(d -> d.compareTo(Duration.ofSeconds(60)) > 0 ? Duration.ofSeconds(60) : d)
                .orElse(Duration.ofSeconds((long) Math.pow(2, attempt)));
    }

    private static void sleep(Duration d) {
        try {
            Thread.sleep(d.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", e);
        }
    }

    private static String abbreviate(String s) {
        return s.length() > 500 ? s.substring(0, 500) + "..." : s;
    }

    // ------------------------------------------------------------------ response

    BetaMessage toBetaMessage(JsonNode resp) {
        JsonNode choice = resp.path("choices").path(0);
        JsonNode msg = choice.path("message");
        ObjectNode out = json.createObjectNode();
        out.put("id", resp.path("id").asText("msg_" + UUID.randomUUID()));
        out.put("type", "message");
        out.put("role", "assistant");
        out.put("model", resp.path("model").asText(cfg.model()));
        out.putNull("container");
        out.putNull("stop_sequence");
        out.putNull("stop_details");
        out.putNull("context_management");

        ArrayNode content = out.putArray("content");
        String text = msg.path("content").isTextual() ? msg.path("content").asText() : "";
        if (!text.isBlank()) {
            content.addObject().put("type", "text").put("text", text);
        }
        JsonNode calls = msg.path("tool_calls");
        for (JsonNode call : calls) {
            ObjectNode use = content.addObject();
            use.put("type", "tool_use");
            use.put("id", call.path("id").asText("call_" + UUID.randomUUID().toString().substring(0, 8)));
            use.put("name", call.path("function").path("name").asText());
            use.set("input", parseArguments(call.path("function").path("arguments")));
        }

        String finish = choice.path("finish_reason").asText("stop");
        String stop = switch (finish) {
            case "length" -> "max_tokens";
            case "content_filter" -> "refusal";
            default -> calls.isArray() && !calls.isEmpty() ? "tool_use" : "end_turn";
        };
        out.put("stop_reason", stop);

        JsonNode usage = resp.path("usage");
        out.putObject("usage")
                .put("input_tokens", usage.path("prompt_tokens").asLong(0))
                .put("output_tokens", usage.path("completion_tokens").asLong(0))
                .put("cache_read_input_tokens", 0)
                .put("cache_creation_input_tokens", 0);
        try {
            return json.treeToValue(out, BetaMessage.class);
        } catch (IOException e) {
            throw new IllegalStateException("Could not convert provider response", e);
        }
    }

    /**
     * Arguments arrive as a JSON string. Smaller open models sometimes produce invalid JSON; we then pass an empty
     * object, ToolRegistry reports the missing fields back to the model, and it gets a chance to retry.
     */
    private JsonNode parseArguments(JsonNode args) {
        if (args.isObject()) {
            return args;
        }
        try {
            JsonNode parsed = json.readTree(args.asText("{}"));
            return parsed != null && parsed.isObject() ? parsed : json.createObjectNode();
        } catch (IOException e) {
            return json.createObjectNode();
        }
    }
}
