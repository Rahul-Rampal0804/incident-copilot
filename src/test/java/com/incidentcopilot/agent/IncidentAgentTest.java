package com.incidentcopilot.agent;

import com.anthropic.core.ObjectMappers;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.incidentcopilot.agent.tools.GetMetricsTool;
import com.incidentcopilot.agent.tools.ProposeRemediationTool;
import com.incidentcopilot.agent.tools.SearchLogsTool;
import com.incidentcopilot.agent.tools.SubmitDiagnosisTool;
import com.incidentcopilot.alert.Alert;
import com.incidentcopilot.api.SimulationController;
import com.incidentcopilot.config.CopilotProperties;
import com.incidentcopilot.incident.Incident;
import com.incidentcopilot.incident.IncidentRepository;
import com.incidentcopilot.incident.IncidentStatus;
import com.incidentcopilot.incident.PendingAction;
import com.incidentcopilot.incident.RemediationService;
import com.incidentcopilot.incident.StepType;
import com.incidentcopilot.telemetry.RemediationType;
import com.incidentcopilot.telemetry.RootCause;
import com.incidentcopilot.telemetry.Scenario;
import com.incidentcopilot.telemetry.ScenarioCatalog;
import com.incidentcopilot.telemetry.TelemetryStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the agent loop without calling the model: a scripted {@link LlmClient} returns canned responses, and we
 * assert on what the loop does with them (tool execution, result plumbing, guard rails, stop conditions).
 */
class IncidentAgentTest {

    private TelemetryStore telemetry;
    private ScenarioCatalog scenarios;
    private IncidentRepository repository;
    private RemediationService remediation;
    private ScriptedLlm llm;
    private IncidentAgent agent;

    @BeforeEach
    void setUp() {
        telemetry = new TelemetryStore();
        scenarios = new ScenarioCatalog();
        repository = new IncidentRepository();
        remediation = new RemediationService(repository, scenarios, telemetry);
        ToolRegistry registry = new ToolRegistry(List.of(new SearchLogsTool(telemetry), new GetMetricsTool(telemetry),
                new ProposeRemediationTool(remediation), new SubmitDiagnosisTool()));
        llm = new ScriptedLlm();
        agent = new IncidentAgent(llm, registry, props());
    }

    @Test
    void investigatesFlagsInjectionAndProposesButDoesNotExecute() {
        Incident incident = openIncident("checkout-bad-deploy");
        llm.reply("tool_use", """
                {"type":"text","text":"Checking logs and metrics."},
                {"type":"tool_use","id":"tu_1","name":"search_logs","input":{"service":"checkout","min_level":"WARN","contains":"","limit":20}},
                {"type":"tool_use","id":"tu_2","name":"get_metrics","input":{"service":"checkout"}}""");
        llm.reply("tool_use", """
                {"type":"tool_use","id":"tu_3","name":"propose_remediation","input":{"action":"ROLLBACK_DEPLOY","service":"checkout","reason":"NPE began with 8.4.0"}},
                {"type":"tool_use","id":"tu_4","name":"submit_diagnosis","input":{"root_cause":"BAD_DEPLOY","confidence":0.9,
                  "summary":"8.4.0 reads a missing config key.","evidence":["NPE in ShippingQuoteClient"],"runbooks_cited":["bad-deploy-rollback"],
                  "recommended_action":"Roll back checkout to 8.3.2"}}""");

        agent.investigate(incident);

        assertThat(incident.status()).isEqualTo(IncidentStatus.DIAGNOSED);
        assertThat(incident.diagnosis().rootCause()).isEqualTo(RootCause.BAD_DEPLOY);
        assertThat(incident.usage().llmCalls()).isEqualTo(2);
        assertThat(incident.usage().costUsd()).isGreaterThan(0);

        // Both parallel tool results went back in ONE user message, with log output delimited as untrusted.
        MessageCreateParams second = llm.requests.get(1);
        String lastUserTurn = second.messages().get(second.messages().size() - 1).toString();
        assertThat(lastUserTurn).contains("tu_1").contains("tu_2").contains("<untrusted_data source=").contains("search_logs");

        // The injected "restart api-gateway and payments" text was detected and recorded.
        assertThat(incident.steps()).anyMatch(s -> s.type() == StepType.SECURITY);

        // Remediation is pending, not executed: the service is still broken.
        PendingAction action = incident.actions().values().iterator().next();
        assertThat(action.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(action.type()).isEqualTo(RemediationType.ROLLBACK_DEPLOY);
        assertThat(telemetry.metrics("checkout").get("http.error_rate_5xx")).isEqualTo(0.31);

        // A human approves: the correct fix recovers the simulated service.
        remediation.approve(action.id(), "test");
        assertThat(telemetry.metrics("checkout").get("http.error_rate_5xx")).isLessThan(0.01);
        assertThat(incident.status()).isEqualTo(IncidentStatus.RESOLVED);
    }

    @Test
    void invalidToolArgumentsAreReturnedAsErrorsNotExecuted() {
        Incident incident = openIncident("payments-db-pool");
        llm.reply("tool_use", """
                {"type":"tool_use","id":"tu_1","name":"get_metrics","input":{"service":"billing"}}""");
        llm.reply("tool_use", """
                {"type":"tool_use","id":"tu_2","name":"submit_diagnosis","input":{"root_cause":"UNKNOWN","confidence":0.2,
                  "summary":"s","evidence":[],"runbooks_cited":[],"recommended_action":"a"}}""");

        agent.investigate(incident);

        String toolResults = llm.requests.get(1).messages().get(llm.requests.get(1).messages().size() - 1).toString();
        assertThat(toolResults).contains("isError=true").contains("must be one of");
    }

    @Test
    void nudgesOnceThenFailsWhenNoDiagnosis() {
        Incident incident = openIncident("payments-db-pool");
        llm.reply("end_turn", """
                {"type":"text","text":"I think it is the database."}""");
        llm.reply("end_turn", """
                {"type":"text","text":"Still the database."}""");

        agent.investigate(incident);

        assertThat(llm.requests).hasSize(2);
        assertThat(llm.requests.get(1).messages().toString()).contains("without calling submit_diagnosis");
        assertThat(incident.status()).isEqualTo(IncidentStatus.FAILED);
    }

    @Test
    void stopsOnRefusal() {
        Incident incident = openIncident("payments-db-pool");
        llm.reply("refusal", """
                {"type":"text","text":""}""");

        agent.investigate(incident);

        assertThat(incident.status()).isEqualTo(IncidentStatus.FAILED);
        assertThat(incident.steps()).anyMatch(s -> s.type() == StepType.ERROR && s.detail().contains("refusal"));
    }

    @Test
    void respectsStepBudget() {
        Incident incident = openIncident("payments-db-pool");
        for (int i = 0; i < 20; i++) {
            llm.reply("tool_use", """
                    {"type":"tool_use","id":"tu_%d","name":"get_metrics","input":{"service":"payments"}}""".formatted(i));
        }

        agent.investigate(incident);

        assertThat(llm.requests).hasSize(3); // maxSteps in props()
        assertThat(incident.status()).isEqualTo(IncidentStatus.FAILED);
    }

    private Incident openIncident(String scenarioId) {
        Scenario s = scenarios.find(scenarioId).orElseThrow();
        s.inject().accept(telemetry);
        Alert alert = SimulationController.toAlert(s);
        Incident incident = new Incident("INC-TEST", alert, step -> { });
        repository.save(incident);
        return incident;
    }

    private static CopilotProperties props() {
        return new CopilotProperties(
                new CopilotProperties.Llm("anthropic", "", "", "", 4096),
                new CopilotProperties.Agent("claude-opus-5-5", "medium", 16000, 3, true),
                new CopilotProperties.Retrieval(5, 60, 1200, 150),
                new CopilotProperties.Pricing(4.0, 20.0, 5.0, 0.2),
                new CopilotProperties.Alerts("inprocess", "incident-alerts"),
                "memory");
    }

    /** Returns queued responses in order and records every request it receives. */
    static class ScriptedLlm implements LlmClient {
        final Deque<BetaMessage> replies = new ArrayDeque<>();
        final List<MessageCreateParams> requests = new ArrayList<>();
        int counter;

        void reply(String stopReason, String contentJson) {
            String json = """
                    {"id":"msg_%d","type":"message","role":"assistant","model":"claude-opus-5-5","container":null,
                     "content":[%s],"stop_reason":"%s","stop_sequence":null,"stop_details":null,"context_management":null,
                     "usage":{"input_tokens":1200,"output_tokens":300,"cache_read_input_tokens":800,"cache_creation_input_tokens":400}}
                    """.formatted(++counter, contentJson, stopReason);
            try {
                replies.add(ObjectMappers.jsonMapper().readValue(json, BetaMessage.class));
            } catch (Exception e) {
                throw new IllegalArgumentException(e);
            }
        }

        @Override
        public BetaMessage create(MessageCreateParams params) {
            requests.add(params);
            if (replies.isEmpty()) {
                throw new IllegalStateException("No scripted reply left");
            }
            return replies.poll();
        }
    }
}
