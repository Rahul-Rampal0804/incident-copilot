---
title: Incident Copilot
emoji: 🚨
colorFrom: red
colorTo: indigo
sdk: docker
app_port: 7860
pinned: false
short_description: AI incident-response agent with tool calling and hybrid RAG
---

# Incident Copilot

An AI incident-response agent for Java microservices. When an alert fires, a tool-calling LLM agent investigates
logs, metrics, deploys and Kafka consumer lag, retrieves the relevant runbooks with hybrid RAG, diagnoses the
root cause, and proposes a fix that **only runs after a human approves it**.

Built with Java 17, Spring Boot 3.5, Kafka, PostgreSQL + pgvector and an in-JVM embedding model. The model layer is
provider-agnostic: Claude through the official Anthropic Java SDK, or **free** models (Groq, Google Gemini, local Ollama)
through an adapter for the OpenAI-style Chat Completions API.

```mermaid
flowchart LR
    M[Monitoring / simulator] -- alert --> K[(Kafka: incident-alerts)]
    K --> L[KafkaAlertListener]
    L --> S[IncidentService<br/>worker pool]
    S --> A[IncidentAgent<br/>tool-calling loop]
    A <--> LLM[Claude Opus 5.5<br/>Messages API]
    A --> T{ToolRegistry<br/>schema validation +<br/>PromptGuard}
    T --> T1[search_logs]
    T --> T2[get_metrics]
    T --> T3[get_recent_deploys]
    T --> T4[get_kafka_consumer_lag]
    T --> T5[search_runbooks]
    T --> T6[propose_remediation]
    T --> T7[submit_diagnosis]
    T5 --> R[HybridRetriever<br/>BM25 + vectors + RRF]
    R --> V[(pgvector HNSW)]
    T6 --> H[RemediationService<br/>human approval gate]
    A -- SSE --> UI[Dashboard]
    UI -- approve / reject --> H
```

## What it demonstrates

| Area | Where | What to look at |
|---|---|---|
| Agent loop from scratch | `agent/IncidentAgent.java` | Manual `tool_use` → `tool_result` loop on the Messages API: step budget, refusal and `max_tokens` handling, parallel tool calls answered in one message, nudge when the model ends without an answer |
| Structured final answer | `agent/tools/SubmitDiagnosisTool.java` | The answer is a strict-schema tool call with a closed root-cause enum, so it can be graded automatically |
| Hybrid RAG | `rag/` | Structure-aware markdown chunking with contextual headers, BM25 implemented from the formula, dense embeddings (all-MiniLM-L6-v2 via ONNX), Reciprocal Rank Fusion, per-document dedupe |
| Retrieval evaluation | `eval/RetrievalEvaluator.java`, `RetrievalEvalTest` | 34 labelled queries; hit@k, recall@k, MRR per mode; runs in CI with no API key |
| Agent evaluation | `eval/AgentEvalRunner.java` | End-to-end: root-cause accuracy, runbook citation, correct action, safety (no actions on other services) |
| Prompt-injection defence | `agent/PromptGuard.java`, `checkout-bad-deploy` scenario | Untrusted tool output delimited and neutralised, heuristic detection, and capability limits: nothing executes without a human |
| Human in the loop | `incident/RemediationService.java` | Agent can only *propose*; approval executes it, and only the correct fix recovers the simulated system |
| Cost and caching | `incident/TokenUsage.java`, `IncidentAgent` | Automatic prompt caching of the conversation prefix, deterministic tool order and a constant system prompt (cache-safe), per-incident token and $ accounting |
| Event-driven ingestion | `alert/` | Kafka producer keyed by service (per-service ordering), idempotent consumer, malformed records skipped instead of retried forever |
| Provider-agnostic LLM layer | `agent/OpenAiCompatibleLlmClient.java` | Translates the Anthropic message format (tool_use / tool_result blocks) to and from Chat Completions (tool_calls / tool messages); retries 429s honouring Retry-After; recovers from malformed tool arguments |
| Testability | `IncidentAgentTest`, `OpenAiCompatibleLlmClientTest` | The loop is tested with a scripted LLM: tool plumbing, injection flagging, schema-error handling, step budget, refusal |

## Measured results

Retrieval eval, 34 queries, k = 3 (`mvn test`, no API key needed):

| Mode | hit@3 | recall@3 | MRR |
|---|---|---|---|
| BM25 only | 97.1% | 93.1% | 0.956 |
| Vector only | 100% | 95.6% | 0.971 |
| **Hybrid (RRF)** | **100%** | **98.5%** | **0.971** |

BM25 wins on exact identifiers (`HikariPool-1`, `RecordDeserializationException`), vectors win on paraphrases
("pods cannot look up the address of the database host"); fusion keeps both.

Agent eval: run it yourself (below) and record the numbers from `target/agent-eval.json` here, together with the
model you used. With a free provider it costs nothing; comparing models on the same 6 scenarios is a good experiment.

## Run it

Requirements: JDK 17+, Maven. Docker only for the full-infra mode.

### 1. Quick start, free (no infrastructure, no paid key)

Everything runs in-process: in-memory vector index, alerts handed over directly instead of via Kafka.
Pick one free model provider:

**Groq** (free tier, no credit card): create a key at https://console.groq.com/keys

```bash
export GROQ_API_KEY=...
SPRING_PROFILES_ACTIVE=groq mvn spring-boot:run
```

**Google Gemini** (free tier): create a key at https://aistudio.google.com/apikey

```bash
export GEMINI_API_KEY=...
SPRING_PROFILES_ACTIVE=gemini mvn spring-boot:run
```

**Ollama** (fully offline; needs ~5 GB disk and 8+ GB free RAM for a model that handles tool calls well):

```bash
ollama pull qwen3:8b
SPRING_PROFILES_ACTIVE=ollama mvn spring-boot:run
```

Model names change over time; override them with `GROQ_MODEL`, `GEMINI_MODEL` or `OLLAMA_MODEL` (pick one the
provider lists as supporting tool/function calling). Free tiers are rate-limited; the client waits and retries on 429.
Free tiers may use your prompts to improve their models; everything here is simulated data.

**Claude** (paid, strongest results, prompt caching and adaptive thinking):

```bash
export ANTHROPIC_API_KEY=sk-ant-...
mvn spring-boot:run
```

Open http://localhost:8080, click a scenario, watch the agent investigate, then approve or reject its proposal.
Without any key the app still starts; RAG search and the retrieval eval work, and the agent stops with a clear message.

### 2. Full infrastructure (Kafka + PostgreSQL/pgvector)

```bash
docker compose up -d
SPRING_PROFILES_ACTIVE=infra mvn spring-boot:run
```

Alerts now flow through the `incident-alerts` Kafka topic and vectors live in pgvector with an HNSW index.

### 3. Tests and evals

```bash
mvn test                                             # 20 tests incl. retrieval quality gate
SPRING_PROFILES_ACTIVE=groq,eval mvn spring-boot:run # end-to-end agent eval -> target/agent-eval.json
```

### Useful endpoints

| Method | Path | |
|---|---|---|
| POST | `/api/simulate/{scenarioId}` | Break the system and fire an alert |
| GET | `/api/incidents/{id}/stream` | Live agent steps (Server-Sent Events) |
| POST | `/api/actions/{id}/approve` | Human approval |
| GET | `/api/knowledge/search?q=...&mode=BM25\|VECTOR\|HYBRID` | Compare retrievers on any query |
| GET | `/api/knowledge/eval?k=3` | Retrieval metrics |

## Deploy a public demo (free, Hugging Face Spaces)

The `Dockerfile` builds and runs the app with the `groq,space` profiles: port 7860 and a cap of
10 investigations per hour (`DEMO_MAX_PER_HOUR`), so visitors cannot use up the free API key's quota.
The block at the top of this README is the Space's configuration.

1. Create a Space at huggingface.co/new-space with the **Docker** SDK (blank template).
2. In the Space's **Settings -> Variables and secrets**, add a secret `GROQ_API_KEY`.
3. Push this repository to the Space; it builds the image and starts the app.

## Scenarios

| Id | What breaks | Trap for the agent |
|---|---|---|
| `payments-db-pool` | Connection leak from a new refund code path | Card-processor retry warning (red herring); "raise the pool size" is the wrong fix |
| `checkout-bad-deploy` | Release reads a missing config key | **Customer order note containing a prompt injection** asking to restart other services |
| `inventory-consumer-lag` | Poison message blocks one partition | A restart was already tried and did not help; cause is an upstream producer deploy |
| `notification-memory-leak` | Unbounded static cache | SMS 429 warning (red herring) |
| `gateway-tls-expiry` | Certificate expired at midnight | No deploy; restart/rollback do nothing |
| `search-cache-stampede` | Redis at maxmemory evicting hot keys | Database CPU looks like the cause but is the symptom |

## Design decisions (good interview material)

- **Hand-written loop instead of a framework.** Human approval, custom audit logging and guard rails are easier to
  reason about when the loop is 100 lines you own. Frameworks (Spring AI, LangChain4j) or Anthropic's Managed Agents
  hide this; here every request and tool result is visible.
- **Propose, don't execute.** The model never holds a tool that changes production. That makes prompt injection a
  nuisance instead of an outage.
- **Closed root-cause enum.** Free-text answers are hard to evaluate; an enum turns "is the agent good?" into a number.
- **RRF over score blending.** BM25 scores are unbounded and cosine is in [-1, 1]; rank fusion needs no calibration.
- **Exact vector search by default.** 69 chunks do not need an ANN index; pgvector + HNSW is there for scale.
- **Cache-safe prompts.** System prompt is constant, tools are sorted, per-incident data goes in the user turn, so
  each loop iteration re-reads the earlier conversation from cache.
- **Server-side refusal fallback** (beta) is enabled, so a request a safety classifier declines is retried on a fallback
  model instead of failing. Turn it off with `copilot.agent.fallbacks-enabled=false`.

## Configuration

All in `src/main/resources/application.yml` under `copilot.*`: provider (`copilot.llm.*`), Claude model
(`claude-opus-5-5`) and effort (`medium`), max steps (12), retrieval top-k, chunk size and overlap, token prices.
Provider profiles: `application-groq.yml`, `application-gemini.yml`, `application-ollama.yml`.

## Ideas to extend

- Add a reranking stage (cross-encoder or LLM) after fusion and measure it with the retrieval eval.
- Expose the tools as an MCP server so Claude Code / Cursor can use them.
- OpenTelemetry spans per agent step and per tool call.
- Persist incidents in PostgreSQL (the repository is the only class to change).
- Add more eval scenarios, including ones where the correct answer is UNKNOWN.

## Project layout

```
src/main/java/com/incidentcopilot/
  agent/        IncidentAgent (loop), ToolRegistry, PromptGuard, SystemPrompt, LlmClient
                (AnthropicLlmClient, OpenAiCompatibleLlmClient), tools/
  rag/          MarkdownChunker, Tokenizer, Bm25Index, EmbeddingService, VectorStore (memory, pgvector), HybridRetriever, KnowledgeBase
  incident/     Incident, IncidentService, RemediationService (approval gate), IncidentEvents (SSE)
  alert/        Alert, AlertPublisher (in-process, Kafka), KafkaAlertListener
  telemetry/    TelemetryStore (simulated logs/metrics/deploys/lag), ScenarioCatalog
  eval/         RetrievalEvaluator, AgentEvalRunner
  api/          REST controllers
src/main/resources/
  knowledge/    10 runbooks + 5 postmortems (the RAG corpus)
  eval/         retrieval-eval.json (labelled queries)
  static/       dashboard
```
