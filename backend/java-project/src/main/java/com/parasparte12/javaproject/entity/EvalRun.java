package com.parasparte12.javaproject.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The result of running every evaluation question of a repository through retrieval once. */
@Entity
@Table(name = "eval_runs", indexes = @Index(columnList = "repository_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EvalRun {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "repository_id", nullable = false)
    private UUID repositoryId;

    /** Free text such as "baseline" or "hybrid", used to compare runs. */
    @Column(nullable = false, length = 100)
    private String label;

    /** "hybrid" or "vector"; null for runs made before the mode was recorded. */
    @Column(name = "retrieval_mode", length = 20)
    private String retrievalMode;

    /** How many chunks retrieval was allowed to return per question. */
    @Column(nullable = false)
    private int k;

    @Column(name = "question_count", nullable = false)
    private int questionCount;

    /** Share of questions (0..1) where an expected file appeared in the top k chunks. */
    @Column(name = "hit_at_k", nullable = false)
    private double hitAtK;

    /** Mean reciprocal rank (0..1): 1 when the first chunk is always an expected file. */
    @Column(nullable = false)
    private double mrr;

    @Column(name = "avg_chunks", nullable = false)
    private double avgChunks;

    /** Share of keywords found in the retrieved text; null when no question has keywords. */
    @Column(name = "keyword_recall")
    private Double keywordRecall;

    /** Per-question results as JSON. */
    @Column(columnDefinition = "TEXT")
    private String details;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
