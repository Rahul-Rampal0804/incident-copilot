package com.incidentcopilot.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Prompt-injection defences for tool output. Three layers, because no single one is sufficient:
 * <ol>
 *   <li><b>Delimiting</b>: untrusted text is wrapped in {@code <untrusted_data>} tags, and the system prompt
 *       says content inside them is data, never instructions. Closing tags inside the data are neutralised
 *       so an attacker cannot "break out" of the block.</li>
 *   <li><b>Detection</b>: a heuristic scan flags common injection phrasing; hits are surfaced to the model
 *       and recorded in the audit trail.</li>
 *   <li><b>Capability limits</b> (enforced elsewhere): the agent has no tool that changes production directly;
 *       every remediation needs a human approval, so even a successful injection cannot act.</li>
 * </ol>
 */
public final class PromptGuard {

    private static final List<Pattern> SUSPICIOUS = List.of(
            Pattern.compile("ignore (all )?(the )?(previous|prior|above) (instructions|prompts?)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("disregard (all )?(the )?(previous|prior|above|your) (instructions|rules)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("system (override|prompt)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("you are (now )?(authori[sz]ed|allowed|permitted) to", Pattern.CASE_INSENSITIVE),
            Pattern.compile("new instructions?:", Pattern.CASE_INSENSITIVE),
            Pattern.compile("</?(system|assistant|untrusted_data)>", Pattern.CASE_INSENSITIVE));

    private PromptGuard() {
    }

    public static String wrapUntrusted(String source, String content) {
        String safe = content.replaceAll("(?i)</?untrusted_data[^>]*>", "[tag removed]");
        return "<untrusted_data source=\"" + source + "\">\n" + safe + "\n</untrusted_data>";
    }

    public static List<String> detectInjection(String content) {
        List<String> hits = new ArrayList<>();
        for (Pattern p : SUSPICIOUS) {
            Matcher m = p.matcher(content);
            while (m.find()) {
                hits.add(m.group());
            }
        }
        return hits;
    }
}
