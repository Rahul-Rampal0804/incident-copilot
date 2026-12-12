package com.incidentcopilot.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.incidentcopilot.agent.tools.GetMetricsTool;
import com.incidentcopilot.agent.tools.ProposeRemediationTool;
import com.incidentcopilot.agent.tools.SearchLogsTool;
import com.incidentcopilot.agent.tools.SubmitDiagnosisTool;
import com.incidentcopilot.api.SimulationController;
import com.incidentcopilot.config.CopilotProperties;
import com.incidentcopilot.incident.Incident;
import com.incidentcopilot.incident.IncidentRepository;
import com.incidentcopilot.incident.IncidentStatus;
import com.incidentcopilot.incident.RemediationService;
import com.incidentcopilot.incident.StepType;
import com.incidentcopilot.telemetry.RootCause;
import com.incidentcopilot.telemetry.Scenario;
import com.incidentcopilot.telemetry.ScenarioCatalog;
import com.incidentcopilot.telemetry.TelemetryStore;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the real agent loop through {@link OpenAiCompatibleLlmClient} against a fake Chat Completions server
 * on localhost, so the format translation is verified in both directions without any API key.
 */
class OpenAiCompatibleLlmClientTest {

    private final ObjectMapper json = new ObjectMapper();
    private HttpServer server;
    private final Deque<String> replies = new ArrayDeque<>();
    private final List<JsonNode> requests = new ArrayList<>();
    private int status = 200;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            requests.add(json.readTree(exchange.getRequestBody()));
            byte[] body = (status == 200 ? replies.poll() : "{\"error\":\"bad request\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void fullInvestigationThroughChatCompletionsFormat() {
        replies.add(reply("tool_calls", """
                "content": "Looking at logs and metrics.",
                "tool_calls": [
                  {"id":"call_1","type":"function","function":{"name":"search_logs","arguments":"{\\"service\\":\\"checkout\\",\\"min_level\\":\\"WARN\\",\\"contains\\":\\"\\",\\"limit\\":20}"}},
                  {"id":"call_2","type":"function","function":{"name":"get_metrics","arguments":"{\\"service\\":\\"checkout\\"}"}}
                ]"""));
        replies.add(reply("tool_calls", """
                "content": null,
                "tool_calls": [
                  {"id":"call_3","type":"function","function":{"name":"submit_diagnosis","arguments":"{\\"root_cause\\":\\"BAD_DEPLOY\\",\\"confidence\\":0.85,\\"summary\\":\\"8.4.0 broke checkout\\",\\"evidence\\":[\\"NPE\\"],\\"runbooks_cited\\":[\\"bad-deploy-rollback\\"],\\"recommended_action\\":\\"rollback\\"}"}}
                ]"""));

        Incident incident = runAgent();

        assertThat(incident.status()).isEqualTo(IncidentStatus.DIAGNOSED);
        assertThat(incident.diagnosis().rootCause()).isEqualTo(RootCause.BAD_DEPLOY);
        assertThat(incident.usage().inputTokens()).isEqualTo(2 * 900);
        assertThat(incident.steps()).anyMatch(s -> s.type() == StepType.SECURITY);

        // First request: system prompt, alert, and tools in function format, model from config.
        JsonNode first = requests.get(0);
        assertThat(first.path("model").asText()).isEqualTo("test-model");
        assertThat(first.path("messages").get(0).path("role").asText()).isEqualTo("system");
        assertThat(first.path("tools").get(0).path("type").asText()).isEqualTo("function");
        assertThat(first.path("tools").get(0).path("function").path("parameters").has("additionalProperties")).isFalse();

        // Second request: assistant tool_calls echoed back, then one "tool" message per result.
        JsonNode msgs = requests.get(1).path("messages");
        JsonNode assistant = msgs.get(2);
        assertThat(assistant.path("role").asText()).isEqualTo("assistant");
        assertThat(assistant.path("tool_calls")).hasSize(2);
        assertThat(msgs.get(3).path("role").asText()).isEqualTo("tool");
        assertThat(msgs.get(3).path("tool_call_id").asText()).isEqualTo("call_1");
        assertThat(msgs.get(3).path("content").asText()).contains("<untrusted_data");
        assertThat(msgs.get(4).path("tool_call_id").asText()).isEqualTo("call_2");
    }

    @Test
    void malformedArgumentsAreReportedBackToTheModel() {
        replies.add(reply("tool_calls", """
                "content": null,
                "tool_calls": [{"id":"call_1","type":"function","function":{"name":"get_metrics","arguments":"{not json"}}]"""));
        replies.add(reply("stop", "\"content\": \"done\""));
        replies.add(reply("stop", "\"content\": \"still done\""));

        runAgent();

        String toolMsg = requests.get(1).path("messages").toString();
        assertThat(toolMsg).contains("ERROR: Invalid arguments: missing required field 'service'");
    }

    @Test
    void providerErrorsStopTheInvestigationWithAClearMessage() {
        status = 400;

        Incident incident = runAgent();

        assertThat(incident.status()).isEqualTo(IncidentStatus.FAILED);
        assertThat(incident.steps()).anyMatch(s -> s.type() == StepType.ERROR && s.detail().contains("HTTP 400"));
    }

    private Incident runAgent() {
        TelemetryStore telemetry = new TelemetryStore();
        ScenarioCatalog scenarios = new ScenarioCatalog();
        IncidentRepository repo = new IncidentRepository();
        RemediationService remediation = new RemediationService(repo, scenarios, telemetry);
        CopilotProperties props = new CopilotProperties(
                new CopilotProperties.Llm("openai-compatible",
                        "http://127.0.0.1:" + server.getAddress().getPort() + "/v1", "", "test-model", 4096),
                new CopilotProperties.Agent("unused", "medium", 16000, 6, true),
                new CopilotProperties.Retrieval(5, 60, 1200, 150),
                new CopilotProperties.Pricing(0, 0, 0, 0),
                new CopilotProperties.Alerts("inprocess", "t"),
                "memory");
        IncidentAgent agent = new IncidentAgent(new OpenAiCompatibleLlmClient(props),
                new ToolRegistry(List.of(new SearchLogsTool(telemetry), new GetMetricsTool(telemetry),
                        new ProposeRemediationTool(remediation), new SubmitDiagnosisTool())), props);
        Scenario s = scenarios.find("checkout-bad-deploy").orElseThrow();
        s.inject().accept(telemetry);
        Incident incident = new Incident("INC-T", SimulationController.toAlert(s), step -> { });
        repo.save(incident);
        agent.investigate(incident);
        return incident;
    }

    private static String reply(String finishReason, String messageFields) {
        return """
                {"id":"chatcmpl-1","object":"chat.completion","model":"test-model",
                 "choices":[{"index":0,"finish_reason":"%s","message":{"role":"assistant",%s}}],
                 "usage":{"prompt_tokens":900,"completion_tokens":120,"total_tokens":1020}}
                """.formatted(finishReason, messageFields);
    }
}
