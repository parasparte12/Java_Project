package com.parasparte12.javaproject.services.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;

import com.parasparte12.javaproject.dto.CitationDto;
import com.parasparte12.javaproject.entity.MessageRole;
import com.parasparte12.javaproject.services.ai.ConversationHistory.Turn;

/** Conversation memory, follow-up rewriting and the honest "no code found" prompt. Plain Java. */
class ConversationAndPromptTest {

    private static Turn user(String text) {
        return new Turn(MessageRole.USER, text);
    }

    private static Turn assistant(String text) {
        return new Turn(MessageRole.ASSISTANT, text);
    }

    @Test
    void historyKeepsTheNewestMessagesUpToTheCountLimit() {
        List<Turn> all = List.of(user("q1"), assistant("a1"), user("q2"), assistant("a2"), user("q3"));

        assertEquals(List.of(user("q2"), assistant("a2"), user("q3")), ConversationHistory.select(all, 3, 4000));
    }

    @Test
    void historyStaysWithinTheCharacterLimit() {
        String longAnswer = "x".repeat(1000);
        List<Turn> all = List.of(user("old question"), assistant(longAnswer), user("new question"));

        List<Turn> kept = ConversationHistory.select(all, 10, 600);

        assertEquals(2, kept.size());
        assertEquals(MessageRole.ASSISTANT, kept.get(0).role());
        assertTrue(kept.get(0).content().endsWith("..."));
        int total = kept.stream().mapToInt(turn -> turn.content().length()).sum();
        assertTrue(total <= 600, "total was " + total);
    }

    @Test
    void historySkipsBlankMessagesAndCanBeEmpty() {
        assertEquals(List.of(user("q")), ConversationHistory.select(List.of(user("q"), assistant("  ")), 6, 4000));
        assertEquals(List.of(), ConversationHistory.select(List.of(), 6, 4000));
        assertEquals(List.of(), ConversationHistory.select(List.of(user("q")), 0, 4000));
    }

    @Test
    void shortFollowUpIsSearchedWithThePreviousQuestion() {
        assertEquals("How does GitHub login work?\nWhere is it stored?",
                FollowUpRewriter.searchQuery("Where is it stored?", "How does GitHub login work?"));
        assertEquals("How does GitHub login work?\nwhy?",
                FollowUpRewriter.searchQuery("why?", "How does GitHub login work?"));
    }

    @Test
    void completeQuestionsAreNotRewritten() {
        String previous = "How does GitHub login work?";

        assertEquals("What does CryptoConfig do with it?",
                FollowUpRewriter.searchQuery("What does CryptoConfig do with it?", previous)); // exact name
        assertEquals("How are repositories indexed?",
                FollowUpRewriter.searchQuery("How are repositories indexed?", previous)); // no reference back
        assertEquals("Where is it stored?", FollowUpRewriter.searchQuery("Where is it stored?", null)); // first question
    }

    @Test
    void noContextPromptAsksForAnHonestAnswer() {
        ChatPromptBuilder builder = new ChatPromptBuilder();

        String prompt = builder.userPrompt(RetrievedContext.empty(), "How is billing done?");

        assertFalse(RetrievedContext.empty().hasContext());
        assertTrue(prompt.contains("could not find relevant code"));
        assertTrue(prompt.contains("How is billing done?"));
    }

    @Test
    void contextPromptContainsTheCode() {
        ChatPromptBuilder builder = new ChatPromptBuilder();
        RetrievedContext context = new RetrievedContext(
                List.of(new CitationDto("A.java", 1, 2, "java")), "// File: A.java (lines 1-2)\nclass A {}");

        String prompt = builder.userPrompt(context, "What is A?");

        assertTrue(prompt.contains("class A {}"));
        assertFalse(prompt.contains("could not find relevant code"));
    }

    @Test
    void historyBecomesUserAndAssistantMessages() {
        List<Message> messages = new ChatPromptBuilder().historyMessages(List.of(user("q"), assistant("a")));

        assertTrue(messages.get(0) instanceof UserMessage);
        assertTrue(messages.get(1) instanceof AssistantMessage);
        assertEquals("a", messages.get(1).getText());
    }
}
