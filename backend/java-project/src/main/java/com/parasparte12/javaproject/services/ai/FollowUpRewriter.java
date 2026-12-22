package com.parasparte12.javaproject.services.ai;

import java.util.Locale;
import java.util.regex.Pattern;

import com.parasparte12.javaproject.services.ai.retrieval.QueryTerms;

/**
 * Turns a follow-up question into a search query that makes sense on its own. Plain Java, no Spring.
 *
 * <p>"How is it stored?" after "How does GitHub login work?" cannot be searched by itself: "it" means
 * the login. With simple rules (no extra LLM call, which would be slow on a CPU) a short question that
 * refers back to something is searched together with the previous question. Only the search query
 * changes; the model still sees the user's own words.
 */
public final class FollowUpRewriter {

    /** Follow-ups are short; a long question is usually complete on its own. */
    private static final int MAX_FOLLOW_UP_WORDS = 12;

    private static final Pattern REFERS_BACK = Pattern.compile(
            "\\b(it|its|this|that|these|those|they|them|their|there|the same|above|previous|else|more)\\b"
                    + "|^(and|also|so|why|what about|how about|and what|then)\\b");

    private FollowUpRewriter() {
    }

    /**
     * @param question         the new question
     * @param previousQuestion the user's previous question in this chat, or null
     * @return the query to search with
     */
    public static String searchQuery(String question, String previousQuestion) {
        if (previousQuestion == null || previousQuestion.isBlank() || question == null) {
            return question;
        }
        String trimmed = question.trim();
        if (trimmed.split("\\s+").length > MAX_FOLLOW_UP_WORDS || QueryTerms.parse(trimmed).hasExactTerms()) {
            return question; // long or names an exact class/file: complete on its own
        }
        if (!REFERS_BACK.matcher(trimmed.toLowerCase(Locale.ROOT)).find()) {
            return question;
        }
        return previousQuestion.trim() + "\n" + trimmed;
    }
}
