package com.parasparte12.javaproject.services.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.parasparte12.javaproject.dto.CitationDto;

class CitationSelectorTest {

    private static final CitationDto CHAT_SERVICE =
            chip("backend/src/main/java/demo/services/ChatService.java", 1, 40);
    private static final CitationDto CHAT_SERVICE_2 =
            chip("backend/src/main/java/demo/services/ChatService.java", 41, 80);
    private static final CitationDto NOTES = chip("docs/notes-test.md", 1, 1);
    private static final CitationDto ROOT_README = chip("README.md", 1, 30);
    private static final CitationDto FRONTEND_README = chip("frontend/README.md", 1, 10);
    private static final CitationDto API_JS = chip("frontend/src/lib/api.js", 1, 50);
    private static final CitationDto LOGIN_PAGE = chip("frontend/src/pages/LoginPage.jsx", 1, 30);

    /** Seven retrieved chunks, best first, like the notes-test.md case on AXIS. */
    private static final List<CitationDto> RETRIEVED = List.of(
            NOTES, CHAT_SERVICE, ROOT_README, API_JS, CHAT_SERVICE_2, FRONTEND_README, LOGIN_PAGE);

    private static CitationDto chip(String path, int start, int end) {
        return new CitationDto(path, start, end, "text");
    }

    private static List<CitationDto> select(String question, String answer, int max) {
        return new CitationSelector(RETRIEVED, question, max, true).select(answer);
    }

    @Test
    void fileNamedInTheQuestionIsTheOnlyChip() {
        List<CitationDto> chips = select("What does notes-test.md say?",
                "It lists test notes. See also ChatService.java.", 4);

        assertEquals(List.of(NOTES), chips);
    }

    @Test
    void fileNamedInTheQuestionMatchesCaseInsensitively() {
        assertEquals(List.of(NOTES), select("what does NOTES-TEST.MD say", "", 4));
    }

    @Test
    void answerCitingTheFullPathShowsThatFile() {
        List<CitationDto> chips = select("How are chats handled?",
                "The flow lives in backend/src/main/java/demo/services/ChatService.java (lines 1-40).", 4);

        assertEquals(List.of(CHAT_SERVICE, CHAT_SERVICE_2), chips);
    }

    @Test
    void answerCitingAShortPathShowsThatFile() {
        List<CitationDto> chips = select("How are chats handled?",
                "See `services/ChatService.java:41-80` for the streaming part.", 4);

        assertEquals(List.of(CHAT_SERVICE, CHAT_SERVICE_2), chips);
    }

    @Test
    void answerCitingOnlyTheFileNameShowsThatFile() {
        List<CitationDto> chips = select("How does the frontend call the backend?",
                "All requests go through api.js, and LoginPage.jsx starts the sign-in.", 4);

        assertEquals(List.of(API_JS, LOGIN_PAGE), chips);
    }

    @Test
    void shortPathPicksTheRightOneOfTwoFilesWithTheSameName() {
        assertEquals(List.of(FRONTEND_README), select("How do I start the frontend?",
                "Run npm install as described in frontend/README.md.", 4));
        assertEquals(List.of(ROOT_README, FRONTEND_README), select("How do I start it?",
                "Both README.md files explain it.", 4));
    }

    @Test
    void pathsThatWereNotRetrievedAreIgnored() {
        List<CitationDto> chips = select("How are chats handled?",
                "Look at Main.java and pom.xml, and at ChatService.java.", 4);

        assertEquals(List.of(CHAT_SERVICE, CHAT_SERVICE_2), chips);
    }

    @Test
    void answerCitingNothingRetrievedFallsBackToTheTopChunks() {
        List<CitationDto> chips = select("How are chats handled?",
                "Chats are stored per repository. See Unknown.java.", 4);

        assertEquals(List.of(NOTES, CHAT_SERVICE, ROOT_README, API_JS), chips);
    }

    @Test
    void chipsAreCappedInEveryRule() {
        assertEquals(2, select("How are chats handled?", "nothing cited", 2).size());
        assertEquals(List.of(CHAT_SERVICE), select("How are chats handled?", "See ChatService.java.", 1));
        assertEquals(7, select("Explain everything", "", 20).size());
    }

    @Test
    void citationsFromTheAnswerCanBeTurnedOff() {
        List<CitationDto> chips = new CitationSelector(RETRIEVED, "How are chats handled?", 3, false)
                .select("See ChatService.java.");

        assertEquals(List.of(NOTES, CHAT_SERVICE, ROOT_README), chips);
    }

    @Test
    void noRelevantCodeMeansNoChips() {
        CitationSelector selector = new CitationSelector(List.of(), "What does notes-test.md say?", 4, true);

        assertTrue(selector.select("I could not find relevant code.").isEmpty());
        assertTrue(new CitationSelector(null, "q", 4, true).select(null).isEmpty());
    }

    @Test
    void duplicateChunksAreShownOnce() {
        List<CitationDto> chips = new CitationSelector(List.of(NOTES, NOTES, API_JS), "q", 4, true).select("");

        assertEquals(List.of(NOTES, API_JS), chips);
    }

    @Test
    void mentionsAreNormalisedAndMatchOnlyAtFolderBoundaries() {
        assertEquals(Set.of("src/app.java"), CitationSelector.pathMentions("see ./src/App.java."));
        assertEquals(Set.of("src/app.java"), CitationSelector.pathMentions("see src\\App.java"));

        assertTrue(CitationSelector.matchesAny("backend/src/App.java", Set.of("app.java")));
        assertTrue(CitationSelector.matchesAny("backend/src/App.java", Set.of("src/app.java")));
        assertFalse(CitationSelector.matchesAny("backend/src/App.java", Set.of("pp.java")));
        assertFalse(CitationSelector.matchesAny("backend/src/MyApp.java", Set.of("app.java")));
    }
}
