package com.incidentcopilot.agent;

import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaThinkingConfigAdaptive;
import com.anthropic.models.beta.messages.BetaToolResultBlockParam;
import com.anthropic.models.beta.messages.BetaToolUseBlock;
import com.anthropic.models.beta.messages.BetaUsage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.incidentcopilot.agent.tools.SubmitDiagnosisTool;
import com.incidentcopilot.alert.Alert;
import com.incidentcopilot.config.CopilotProperties;
import com.incidentcopilot.incident.Incident;
import com.incidentcopilot.incident.IncidentStatus;
import com.incidentcopilot.incident.StepType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The agent loop, written by hand on the Messages API (no framework) so every step is visible:
 *
 * <pre>
 *   send alert + tools  ->  model replies with tool_use blocks  ->  run tools  ->  send tool_result blocks
 *        ^                                                                              |
 *        +------------------------------------------------------------------------------+
 *   until the model calls submit_diagnosis, or the step budget runs out.
 * </pre>
 *
 * Production concerns handled here: a hard step budget, refusal / max_tokens stop reasons, all tool results of
 * one turn returned in a single message (keeps parallel tool calls working), prompt caching of the growing
 * conversation prefix, token + cost accounting, and a full audit trail of every step.
 */
@Component
public class IncidentAgent {

    private static final Logger log = LoggerFactory.getLogger(IncidentAgent.class);

    private final LlmClient llm;
    private final ToolRegistry tools;
    private final CopilotProperties props;

    public IncidentAgent(LlmClient llm, ToolRegistry tools, CopilotProperties props) {
        this.llm = llm;
        this.tools = tools;
        this.props = props;
    }

    public void investigate(Incident incident) {
        incident.status(IncidentStatus.INVESTIGATING);
        CopilotProperties.Agent cfg = props.agent();

        MessageCreateParams.Builder request = MessageCreateParams.builder()
                .model(cfg.model())
                .maxTokens(cfg.maxTokens())
                .system(SystemPrompt.TEXT)
                // Adaptive thinking: the model decides how much to reason per step. "summarized" returns a
                // readable summary of that reasoning, which we stream to the dashboard.
                .thinking(BetaThinkingConfigAdaptive.builder()
                        .display(BetaThinkingConfigAdaptive.Display.SUMMARIZED).build())
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.of(cfg.effort())).build())
                // Automatic prompt caching: each request re-reads the previous turns from cache (~10x cheaper).
                .cacheControl(BetaCacheControlEphemeral.builder().build())
                .addUserMessage(describe(incident.alert()));
        tools.definitions().forEach(request::addTool);
        if (cfg.fallbacksEnabled()) {
            // If a safety classifier declines the request, the server retries it on a suitable fallback model.
            request.fallbacksDefault().addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01);
        }

        boolean nudged = false;
        try {
            for (int step = 1; step <= cfg.maxSteps(); step++) {
                BetaMessage response = llm.create(request.build());
                recordUsage(incident, response.usage());
                // Append the assistant turn unchanged (thinking blocks included): required for the next request.
                request.addMessage(response);

                List<BetaToolUseBlock> toolUses = new ArrayList<>();
                for (BetaContentBlock block : response.content()) {
                    block.thinking().ifPresent(t -> {
                        if (!t.thinking().isBlank()) incident.addStep(StepType.THINKING, "Reasoning", t.thinking());
                    });
                    block.text().ifPresent(t -> {
                        if (!t.text().isBlank()) incident.addStep(StepType.MESSAGE, "Agent", t.text());
                    });
                    block.toolUse().ifPresent(toolUses::add);
                }

                BetaStopReason stop = response.stopReason().orElse(BetaStopReason.END_TURN);
                if (stop.equals(BetaStopReason.REFUSAL)) {
                    fail(incident, "Model declined the request (refusal stop reason).");
                    return;
                }
                if (stop.equals(BetaStopReason.MAX_TOKENS)) {
                    // A tool call cut off mid-JSON must not be executed.
                    fail(incident, "Response hit max_tokens; output truncated.");
                    return;
                }

                if (toolUses.isEmpty()) {
                    if (incident.diagnosis() == null && !nudged) {
                        nudged = true;
                        request.addUserMessage("You ended your turn without calling " + SubmitDiagnosisTool.NAME
                                + ". Call it now with your best assessment (UNKNOWN with low confidence if needed).");
                        continue;
                    }
                    break;
                }

                // Run every tool the model asked for, then return ALL results in ONE user message.
                List<BetaContentBlockParam> results = new ArrayList<>();
                for (BetaToolUseBlock use : toolUses) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> input = use.input(Map.class);
                    incident.addStep(StepType.TOOL_CALL, use.name(), String.valueOf(input));
                    ToolOutput out = tools.execute(use.name(), input, incident);
                    incident.addStep(StepType.TOOL_RESULT, use.name() + (out.isError() ? " (error)" : ""), out.content());
                    results.add(BetaContentBlockParam.ofToolResult(BetaToolResultBlockParam.builder()
                            .toolUseId(use.id())
                            .content(out.content())
                            .isError(out.isError())
                            .build()));
                }
                if (incident.diagnosis() != null) {
                    break;
                }
                request.addUserMessageOfContentBlockParams(results);
            }
        } catch (RateLimitException e) {
            fail(incident, "Rate limited by the model API after SDK retries: " + e.getMessage());
            return;
        } catch (AnthropicServiceException e) {
            fail(incident, "Model API error " + e.statusCode() + ": " + e.getMessage());
            return;
        } catch (AnthropicException e) {
            fail(incident, "Model client error (are credentials configured? set ANTHROPIC_API_KEY): " + e.getMessage());
            return;
        } catch (IllegalStateException e) {
            fail(incident, "Model provider error: " + e.getMessage());
            return;
        } catch (RuntimeException e) {
            log.error("Agent crashed on {}", incident.id(), e);
            fail(incident, "Agent error: " + e);
            return;
        }

        if (incident.diagnosis() == null) {
            fail(incident, "Step budget (" + cfg.maxSteps() + ") exhausted without a diagnosis.");
        } else if (incident.status() == IncidentStatus.INVESTIGATING) {
            incident.status(IncidentStatus.DIAGNOSED);
        }
        var u = incident.usage();
        incident.addStep(StepType.USAGE, String.format("%d LLM calls, $%.4f", u.llmCalls(), u.costUsd()),
                String.format("input %d, output %d, cache read %d, cache write %d tokens",
                        u.inputTokens(), u.outputTokens(), u.cacheReadTokens(), u.cacheWriteTokens()));
    }

    private void recordUsage(Incident incident, BetaUsage usage) {
        incident.usage(incident.usage().plus(usage.inputTokens(), usage.outputTokens(),
                usage.cacheReadInputTokens().orElse(0L), usage.cacheCreationInputTokens().orElse(0L), props.pricing()));
    }

    private static void fail(Incident incident, String reason) {
        incident.addStep(StepType.ERROR, "Investigation stopped", reason);
        incident.status(IncidentStatus.FAILED);
    }

    static String describe(Alert alert) {
        return """
                New alert. Investigate and diagnose it.

                Alert id: %s
                Service: %s
                Severity: %s
                Title: %s
                Description: %s
                Fired at: %s
                """.formatted(alert.id(), alert.service(), alert.severity(), alert.title(), alert.description(), alert.firedAt());
    }
}
