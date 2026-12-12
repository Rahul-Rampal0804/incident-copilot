package com.incidentcopilot.agent.tools;

import com.incidentcopilot.agent.AgentTool;
import com.incidentcopilot.agent.ToolOutput;
import com.incidentcopilot.config.CopilotProperties;
import com.incidentcopilot.incident.Incident;
import com.incidentcopilot.rag.HybridRetriever;
import com.incidentcopilot.rag.RetrievalMode;
import com.incidentcopilot.rag.RetrievedChunk;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class SearchRunbooksTool implements AgentTool {

    private final HybridRetriever retriever;
    private final int topK;

    public SearchRunbooksTool(HybridRetriever retriever, CopilotProperties props) {
        this.retriever = retriever;
        this.topK = props.retrieval().topK();
    }

    @Override
    public String name() {
        return "search_runbooks";
    }

    @Override
    public String description() {
        return "Search the team's runbooks and past incident postmortems (hybrid keyword + semantic search). "
                + "Use it once you have concrete symptoms, quoting exact error strings when you have them "
                + "(for example 'HikariPool Connection is not available'). Returns the best-matching section of each "
                + "document with its doc_id, which you should cite in your diagnosis.";
    }

    @Override
    public Map<String, Object> properties() {
        return Map.of("query", AgentTool.string("Symptoms, error messages or hypothesis to search for."));
    }

    @Override
    public List<String> required() {
        return List.of("query");
    }

    @Override
    public ToolOutput execute(Map<String, Object> input, Incident incident) {
        List<RetrievedChunk> hits = retriever.search((String) input.get("query"), topK, RetrievalMode.HYBRID);
        if (hits.isEmpty()) {
            return ToolOutput.trusted("No matching runbooks.");
        }
        StringBuilder sb = new StringBuilder();
        for (RetrievedChunk h : hits) {
            sb.append("<document doc_id=\"").append(h.chunk().docId()).append("\" title=\"").append(h.chunk().docTitle())
                    .append("\" section=\"").append(h.chunk().section()).append("\">\n")
                    .append(h.chunk().text()).append("\n</document>\n");
        }
        return ToolOutput.trusted(sb.toString());
    }
}
