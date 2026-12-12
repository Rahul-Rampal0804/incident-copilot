package com.incidentcopilot.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Tokenizer for BM25. Keeps identifiers such as {@code HikariPool-1}, {@code x509} or
 * {@code max.poll.interval.ms} searchable by emitting both the whole token and its parts.
 */
public final class Tokenizer {

    private static final Set<String> STOPWORDS = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "by", "for", "from", "has", "in", "is", "it", "its",
            "of", "on", "or", "that", "the", "to", "was", "were", "will", "with", "this", "we", "our", "after",
            "not", "no", "do", "does", "but", "if", "so", "than", "then", "there", "they", "what", "when", "why",
            "how", "into", "all", "any", "can", "i", "me", "my", "you", "your");

    private Tokenizer() {
    }

    public static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        String lower = text.toLowerCase(Locale.ROOT);
        for (String raw : lower.split("[^a-z0-9._\\-]+")) {
            String token = trimPunctuation(raw);
            if (token.isEmpty()) {
                continue;
            }
            addIfUseful(tokens, token);
            if (token.matches(".*[._\\-].*")) {
                for (String part : token.split("[._\\-]+")) {
                    addIfUseful(tokens, part);
                }
            }
        }
        return tokens;
    }

    private static void addIfUseful(List<String> tokens, String token) {
        if (token.length() > 1 && !STOPWORDS.contains(token)) {
            tokens.add(stem(token));
        }
    }

    private static String trimPunctuation(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && !Character.isLetterOrDigit(s.charAt(start))) start++;
        while (end > start && !Character.isLetterOrDigit(s.charAt(end - 1))) end--;
        return s.substring(start, end);
    }

    /** A deliberately tiny suffix stripper: enough to match "timeouts"/"timeout", "failing"/"fail". */
    static String stem(String t) {
        if (t.length() > 5 && t.endsWith("ing")) return t.substring(0, t.length() - 3);
        if (t.length() > 4 && t.endsWith("ies")) return t.substring(0, t.length() - 3) + "y";
        if (t.length() > 4 && t.endsWith("ed")) return t.substring(0, t.length() - 2);
        if (t.length() > 3 && t.endsWith("s") && !t.endsWith("ss")) return t.substring(0, t.length() - 1);
        return t;
    }
}
