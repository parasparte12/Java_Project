package com.parasparte12.javaproject.services.ai.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class QueryTermsTest {

    @Test
    void extractsCamelPascalSnakeAndDottedIdentifiers() {
        QueryTerms terms = QueryTerms.parse(
                "Where is startIndexing called, what does GithubApiClient do with TOP_K_CHUNKS and app.rag.top-k?");

        assertEquals(List.of("startIndexing", "GithubApiClient", "TOP_K_CHUNKS", "app.rag.top-k"), terms.identifiers());
        assertTrue(terms.hasExactTerms());
    }

    @Test
    void extractsFileNamesAndStripsSentencePunctuation() {
        QueryTerms terms = QueryTerms.parse("What is in pom.xml and src/App.java?");

        assertEquals(List.of("pom.xml", "src/app.java"), terms.fileNames());
        assertTrue(terms.identifiers().isEmpty());
    }

    @Test
    void productNamesAndAbbreviationsAreNotIdentifiers() {
        QueryTerms terms = QueryTerms.parse("How does GitHub login work, e.g. with OAuth?");

        assertTrue(terms.identifiers().isEmpty());
        assertFalse(terms.hasExactTerms());
        assertEquals(List.of("github", "login", "oauth"), terms.words());
    }

    @Test
    void stopWordsAreRemovedFromWords() {
        assertEquals(List.of("purpose"), QueryTerms.parse("What is the purpose of this project?").words());
    }

    @Test
    void detectsOverviewQuestions() {
        assertTrue(QueryTerms.parse("What is the purpose of this project?").overview());
        assertTrue(QueryTerms.parse("Give me an overview of the architecture").overview());
        assertTrue(QueryTerms.parse("What does this app do?").overview());
        assertTrue(QueryTerms.parse("How do I run this project locally?").overview());

        assertFalse(QueryTerms.parse("How does GitHub login work?").overview());
        assertFalse(QueryTerms.parse("Where is CryptoConfig defined?").overview());
    }

    @Test
    void tsQueryUsesOnlyExactNamesAsSafePrefixTerms() {
        assertEquals("githubapiclient:* | app:* | rag:*",
                QueryTerms.parse("How does GithubApiClient fetch app.rag settings?").toTsQuery());
        assertEquals("pom:* | xml:*", QueryTerms.parse("What is in pom.xml?").toTsQuery());
        // plain words are left to vector search: they would match many unrelated chunks
        assertEquals("", QueryTerms.parse("How are the API endpoints or routes defined?").toTsQuery());
        assertEquals("", QueryTerms.parse("how is it?").toTsQuery());
        assertTrue(QueryTerms.parse("x'); DROP TABLE users; --").toTsQuery().matches("[a-z0-9:*| ]*"));
    }
}
