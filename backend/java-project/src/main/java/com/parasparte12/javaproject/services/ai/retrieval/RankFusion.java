package com.parasparte12.javaproject.services.ai.retrieval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reciprocal Rank Fusion (RRF): merges several ranked lists into one. Plain Java, no Spring.
 *
 * <p>Every item gets {@code 1 / (k + rank)} from each list it appears in (rank starts at 1), and the
 * scores are added up. An item found by both vector and keyword search therefore beats an item found by
 * only one of them, and nobody has to compare a cosine similarity with a text-search score.
 */
public final class RankFusion {

    /** An item id and its fused score. */
    public record Fused(String id, double score) {
    }

    private RankFusion() {
    }

    /** One RRF "unit": the score of rank 1 in a single list. Useful to size rerank boosts. */
    public static double unit(int k) {
        return 1.0 / (k + 1);
    }

    /**
     * @param rankedLists lists of ids, best first; duplicates inside one list count only once
     * @param k           the RRF constant (60 in the original paper); must be 0 or more
     * @return all ids, highest fused score first; ties keep the order in which ids were first seen
     */
    public static List<Fused> fuse(List<List<String>> rankedLists, int k) {
        if (k < 0) {
            throw new IllegalArgumentException("k must not be negative");
        }
        Map<String, Double> scores = new LinkedHashMap<>();
        for (List<String> list : rankedLists) {
            List<String> seen = new ArrayList<>();
            for (String id : list) {
                if (seen.contains(id)) {
                    continue;
                }
                seen.add(id);
                scores.merge(id, 1.0 / (k + seen.size()), Double::sum);
            }
        }
        List<Fused> fused = new ArrayList<>(scores.size());
        scores.forEach((id, score) -> fused.add(new Fused(id, score)));
        fused.sort(Comparator.comparingDouble(Fused::score).reversed()); // List.sort is stable
        return fused;
    }
}
