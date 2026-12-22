package com.parasparte12.javaproject.services.indexing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class IndexDiffTest {

    @Test
    void sortsFilesIntoAddedChangedRemovedAndUnchanged() {
        Map<String, String> current = Map.of(
                "src/App.java", "a2",
                "README.md", "r1",
                "src/New.java", "n1");
        Map<String, String> indexed = Map.of(
                "src/App.java", "a1",
                "README.md", "r1",
                "src/Old.java", "o1");

        IndexDiff diff = IndexDiff.between(current, indexed);

        assertEquals(List.of("src/New.java"), diff.added());
        assertEquals(List.of("src/App.java"), diff.changed());
        assertEquals(List.of("src/Old.java"), diff.removed());
        assertEquals(List.of("README.md"), diff.unchanged());
        assertEquals(3, diff.changedFileCount());
        assertTrue(diff.hasChanges());
    }

    @Test
    void filesToEmbedAreAddedAndChangedSortedByPath() {
        IndexDiff diff = IndexDiff.between(
                Map.of("b.java", "new", "a.java", "2", "c.java", "same"),
                Map.of("a.java", "1", "c.java", "same"));

        assertEquals(List.of("a.java", "b.java"), diff.filesToEmbed());
    }

    @Test
    void identicalTreesHaveNoChanges() {
        Map<String, String> files = Map.of("a.java", "1", "b.java", "2");

        IndexDiff diff = IndexDiff.between(files, files);

        assertFalse(diff.hasChanges());
        assertEquals(0, diff.changedFileCount());
        assertEquals(List.of("a.java", "b.java"), diff.unchanged());
    }

    @Test
    void emptyIndexMeansEverythingIsAdded() {
        IndexDiff diff = IndexDiff.between(Map.of("a.java", "1", "b.java", "2"), Map.of());

        assertEquals(List.of("a.java", "b.java"), diff.added());
        assertTrue(diff.removed().isEmpty());
    }

    @Test
    void emptyRepositoryMeansEverythingIsRemoved() {
        IndexDiff diff = IndexDiff.between(Map.of(), Map.of("a.java", "1"));

        assertEquals(List.of("a.java"), diff.removed());
        assertTrue(diff.filesToEmbed().isEmpty());
    }

    @Test
    void renamedFileIsOneRemovedAndOneAdded() {
        IndexDiff diff = IndexDiff.between(Map.of("src/NewName.java", "same"), Map.of("src/OldName.java", "same"));

        assertEquals(List.of("src/NewName.java"), diff.added());
        assertEquals(List.of("src/OldName.java"), diff.removed());
    }
}
