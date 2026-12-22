package com.parasparte12.javaproject.services.overview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.parasparte12.javaproject.services.overview.RepoFacts.ConfigFile;
import com.parasparte12.javaproject.services.overview.RepoFacts.Folder;
import com.parasparte12.javaproject.services.overview.RepoFacts.LanguageCount;
import com.parasparte12.javaproject.services.overview.RepoFacts.Module;

class RepoFactsCollectorTest {

    /** A small full-stack repository like this project: Spring Boot backend, React frontend, Docker. */
    private static final List<String> FULL_STACK = List.of(
            "README.md",
            "docker-compose.yml",
            ".env.example",
            ".github/workflows/ci.yml",
            "backend/java-project/pom.xml",
            "backend/java-project/src/main/java/com/demo/DemoApplication.java",
            "backend/java-project/src/main/java/com/demo/web/RepoController.java",
            "backend/java-project/src/main/java/com/demo/web/ChatController.java",
            "backend/java-project/src/main/resources/application.properties",
            "backend/java-project/src/test/java/com/demo/DemoApplicationTests.java",
            "backend/java-project/target/classes/Leftover.java",
            "frontend/package.json",
            "frontend/vite.config.js",
            "frontend/index.html",
            "frontend/src/main.jsx",
            "frontend/src/App.jsx",
            "frontend/src/components/index.js",
            "frontend/src/components/Chat.jsx",
            "frontend/src/lib/api.js",
            "frontend/node_modules/react/index.js",
            "docs/screenshots/chat.png");

    private final RepoFacts facts = RepoFactsCollector.collect(FULL_STACK);

    @Test
    void dependencyAndBuildOutputFoldersAreIgnored() {
        assertEquals(19, facts.totalFiles());
        assertTrue(facts.entryPoints().stream().noneMatch(path -> path.contains("node_modules")));
    }

    @Test
    void languagesAreCountedByExtensionLargestFirst() {
        // .js and .jsx count as JavaScript; ties are sorted by name; the Java file under target/ is ignored
        assertEquals(List.of(
                new LanguageCount("JavaScript", 6),
                new LanguageCount("Java", 4),
                new LanguageCount("HTML", 1),
                new LanguageCount("Markdown", 1)), facts.languages());
    }

    @Test
    void foldersWithTheirOwnBuildFileAreModules() {
        assertEquals(List.of(new Module("backend/java-project", "Maven"), new Module("frontend", "npm")),
                facts.modules());
    }

    @Test
    void buildContainerAndConfigFilesAreRecognised() {
        List<String> kinds = facts.buildFiles().stream().map(ConfigFile::kind).toList();

        assertTrue(facts.buildFiles().contains(new ConfigFile("docker-compose.yml", "Docker Compose")));
        assertTrue(facts.buildFiles().contains(new ConfigFile("backend/java-project/pom.xml", "Maven build")));
        assertTrue(facts.buildFiles().contains(new ConfigFile("frontend/package.json", "npm package")));
        assertTrue(kinds.contains("Spring Boot config"));
        assertTrue(kinds.contains("Vite config"));
        assertTrue(kinds.contains("GitHub Actions workflow"));
        assertTrue(kinds.contains("Environment template"));
    }

    @Test
    void topLevelStructureListsFoldersByFileCountAndRootFiles() {
        assertEquals(new Folder("frontend", 8), facts.topLevel().get(0));
        assertEquals(new Folder("backend", 6), facts.topLevel().get(1));
        assertEquals(List.of(".env.example", "README.md", "docker-compose.yml"), facts.topLevelFiles());
    }

    @Test
    void entryPointsAreFoundByNameButNotInTestsOrDeepFolders() {
        assertEquals(List.of(
                "frontend/src/main.jsx",
                "backend/java-project/src/main/java/com/demo/DemoApplication.java"), facts.entryPoints());
        assertFalse(facts.entryPoints().contains("frontend/src/components/index.js"));
    }

    @Test
    void rootReadmeIsFound() {
        assertEquals("README.md", facts.readmePath());
        assertNull(RepoFactsCollector.collect(List.of("docs/README.md", "src/main.py")).readmePath());
    }

    @Test
    void pythonAndGoProjectsAreRecognisedToo() {
        RepoFacts python = RepoFactsCollector.collect(List.of("requirements.txt", "app.py", "web/views.py", "Dockerfile"));
        assertEquals(List.of(new Module(".", "Python")), python.modules());
        assertEquals(List.of("app.py"), python.entryPoints());
        assertTrue(python.buildFiles().contains(new ConfigFile("Dockerfile", "Docker image")));

        RepoFacts go = RepoFactsCollector.collect(List.of("go.mod", "cmd/server/main.go"));
        assertEquals(List.of("cmd/server/main.go"), go.entryPoints());
    }

    @Test
    void listsAreCapped() {
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            many.add("folder" + i + "/file.java");
            many.add("service" + i + "/package.json");
        }
        RepoFacts capped = RepoFactsCollector.collect(many);

        assertEquals(RepoFactsCollector.MAX_TOP_LEVEL, capped.topLevel().size());
        assertEquals(RepoFactsCollector.MAX_MODULES, capped.modules().size());
        assertEquals(RepoFactsCollector.MAX_BUILD_FILES, capped.buildFiles().size());
    }

    @Test
    void emptyRepositoryGivesEmptyFacts() {
        RepoFacts empty = RepoFactsCollector.collect(List.of());

        assertEquals(0, empty.totalFiles());
        assertTrue(empty.languages().isEmpty());
        assertNull(empty.readmePath());
    }
}
