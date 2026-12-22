package com.parasparte12.javaproject.services.ai.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.parasparte12.javaproject.services.ai.retrieval.RankFusion.Fused;

class RankFusionTest {

    private static List<String> ids(List<Fused> fused) {
        return fused.stream().map(Fused::id).toList();
    }

    @Test
    void itemFoundByBothListsWins() {
        List<Fused> fused = RankFusion.fuse(List.of(List.of("a", "b", "c"), List.of("c", "d")), 60);

        assertEquals(List.of("c", "a", "b", "d"), ids(fused));
        assertEquals(1.0 / 63 + 1.0 / 61, fused.get(0).score(), 1e-12);
        assertEquals(1.0 / 61, fused.get(1).score(), 1e-12);
    }

    @Test
    void tiesKeepFirstSeenOrder() {
        List<Fused> fused = RankFusion.fuse(List.of(List.of("a"), List.of("b")), 60);

        assertEquals(List.of("a", "b"), ids(fused));
    }

    @Test
    void duplicatesInsideOneListCountOnce() {
        List<Fused> fused = RankFusion.fuse(List.of(List.of("a", "a", "b")), 0);

        assertEquals(1.0, fused.get(0).score(), 1e-12);
        assertEquals(0.5, fused.get(1).score(), 1e-12); // b is rank 2, not 3
    }

    @Test
    void emptyListsGiveEmptyResult() {
        assertEquals(List.of(), RankFusion.fuse(List.of(List.of(), List.of()), 60));
    }

    @Test
    void negativeKIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> RankFusion.fuse(List.of(), -1));
    }

    @Test
    void unitIsTheScoreOfRankOne() {
        assertEquals(1.0 / 61, RankFusion.unit(60), 1e-12);
    }
}
