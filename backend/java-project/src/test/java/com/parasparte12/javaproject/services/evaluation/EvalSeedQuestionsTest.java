package com.parasparte12.javaproject.services.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.parasparte12.javaproject.services.evaluation.EvalSeedQuestions.Seed;

class EvalSeedQuestionsTest {

    /** A small Spring Boot + React project, similar to DevPilot itself. */
    private static final List<String> PATHS = List.of(
            "README.md",
            "frontend/README.md",
            "docker-compose.yml",
            "backend/pom.xml",
            "frontend/package.json",
            "frontend/vite.config.js",
            "frontend/src/main.jsx",
            "backend/src/main/java/com/demo/DemoApplication.java",
            "backend/src/main/java/com/demo/security/GithubOAuth2UserService.java",
            "backend/src/main/java/com/demo/config/SecurityConfig.java",
            "backend/src/main/java/com/demo/controllers/RepoController.java",
            "backend/src/main/java/com/demo/entity/User.java",
            "backend/src/main/resources/application.properties",
            "backend/src/test/java/com/demo/DemoApplicationTests.java");

    private static Map<String, List<String>> byQuestion(List<Seed> seeds) {
        return seeds.stream().collect(Collectors.toMap(Seed::question, Seed::expectedPaths));
    }

    @Test
    void typicalProjectGetsAllEightQuestions() {
        List<Seed> seeds = EvalSeedQuestions.build(PATHS);

        assertEquals(8, seeds.size());
        assertEquals(EvalSeedQuestions.questionCount(), seeds.size());
    }

    @Test
    void expectedPathsFollowTheRulesAndPreferTheRoot() {
        Map<String, List<String>> seeds = byQuestion(EvalSeedQuestions.build(PATHS));

        assertEquals(List.of("README.md", "frontend/README.md"), seeds.get("What is the purpose of this project?"));
        assertEquals(List.of("backend/pom.xml", "frontend/package.json"),
                seeds.get("Which build tool and dependencies does this project use?"));
        assertTrue(seeds.get("Where is the application entry point and how does it start?")
                .containsAll(List.of("frontend/src/main.jsx", "backend/src/main/java/com/demo/DemoApplication.java")));
        assertTrue(seeds.get("How does authentication or login work?")
                .contains("backend/src/main/java/com/demo/security/GithubOAuth2UserService.java"));
        assertTrue(seeds.get("Where is the application configured and which settings exist?")
                .contains("backend/src/main/resources/application.properties"));
        assertEquals(List.of("backend/src/test/java/com/demo/DemoApplicationTests.java"),
                seeds.get("Where are the tests and how are they run?"));
        assertEquals(List.of("backend/src/main/java/com/demo/entity/User.java"),
                seeds.get("What does the main data model look like?"));
        assertEquals(List.of("backend/src/main/java/com/demo/controllers/RepoController.java"),
                seeds.get("How are the API endpoints or routes defined?"));
    }

    @Test
    void questionsWithoutMatchingFilesAreSkipped() {
        List<Seed> seeds = EvalSeedQuestions.build(List.of("README.md", "notes.txt"));

        assertEquals(1, seeds.size());
        assertEquals("What is the purpose of this project?", seeds.get(0).question());
    }

    @Test
    void atMostFivePathsPerQuestion() {
        List<String> manyReadmes = List.of("README.md", "a/README.md", "b/README.md", "c/README.md",
                "d/README.md", "e/README.md", "f/README.md");

        assertEquals(5, EvalSeedQuestions.build(manyReadmes).get(0).expectedPaths().size());
    }
}
