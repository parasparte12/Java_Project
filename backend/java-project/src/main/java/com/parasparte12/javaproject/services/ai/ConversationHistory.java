package com.parasparte12.javaproject.services.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.parasparte12.javaproject.entity.MessageRole;

/**
 * Picks the earlier messages of a chat that are sent to the model. Plain Java, no Spring.
 *
 * <p>The newest messages are kept first, limited both by count and by total characters, so a long
 * conversation never makes the prompt too big for a small local model.
 */
public final class ConversationHistory {

    /** One earlier message. */
    public record Turn(MessageRole role, String content) {
    }

    /** Below this many characters a truncated message is not worth sending. */
    private static final int MIN_PARTIAL_CHARS = 200;

    private ConversationHistory() {
    }

    /**
     * @param messages    earlier messages in chronological order (oldest first)
     * @param maxMessages how many messages to keep at most
     * @param maxChars    upper limit for the total characters of the kept messages
     * @return the kept messages, still oldest first
     */
    public static List<Turn> select(List<Turn> messages, int maxMessages, int maxChars) {
        List<Turn> kept = new ArrayList<>();
        int used = 0;
        for (int i = messages.size() - 1; i >= 0 && kept.size() < maxMessages; i--) {
            Turn turn = messages.get(i);
            if (turn.content() == null || turn.content().isBlank()) {
                continue;
            }
            int remaining = maxChars - used;
            if (turn.content().length() <= remaining) {
                kept.add(turn);
                used += turn.content().length();
                continue;
            }
            if (remaining >= MIN_PARTIAL_CHARS) {
                // keep the start of a long message (usually where the answer's main point is)
                kept.add(new Turn(turn.role(), turn.content().substring(0, remaining - 3) + "..."));
            }
            break;
        }
        Collections.reverse(kept);
        return kept;
    }
}
