package com.parasparte12.javaproject.services.indexing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class RepoTreeFilesTest {

    private final CodeFileFilter filter = new CodeFileFilter();

    @Test
    void keepsEligibleBlobsWithTheirShas() {
        Map<String, Object> tree = Map.of("tree", List.of(
                Map.of("type", "blob", "path", "src/App.java", "size", 100, "sha", "a1"),
                Map.of("type", "tree", "path", "src", "sha", "t1"),
                Map.of("type", "blob", "path", "node_modules/x/index.js", "size", 10, "sha", "n1"),
                Map.of("type", "blob", "path", "src/Huge.java", "size", 500_000, "sha", "h1")));

        RepoTreeFiles files = RepoTreeFiles.from(tree, filter, 102_400);

        assertEquals(Map.of("src/App.java", "a1"), files.blobShas());
        assertFalse(files.truncated());
    }

    @Test
    void reportsATruncatedTree() {
        Map<String, Object> tree = Map.of("truncated", true, "tree", List.of(
                Map.of("type", "blob", "path", "src/App.java", "size", 100, "sha", "a1")));

        assertTrue(RepoTreeFiles.from(tree, filter, 102_400).truncated());
    }

    @Test
    void missingTreeGivesNoFiles() {
        assertTrue(RepoTreeFiles.from(null, filter, 102_400).blobShas().isEmpty());
        assertTrue(RepoTreeFiles.from(Map.of(), filter, 102_400).blobShas().isEmpty());
    }
}
