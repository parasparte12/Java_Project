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

/**
 * A test question for measuring retrieval quality on one repository.
 * Lists are stored as text with one value per line, which keeps the table simple.
 */
@Entity
@Table(name = "eval_questions", indexes = @Index(columnList = "repository_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EvalQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "repository_id", nullable = false)
    private UUID repositoryId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String question;

    /** File paths that a good answer should be based on, one per line. */
    @Column(name = "expected_paths", nullable = false, columnDefinition = "TEXT")
    private String expectedPaths;

    /** Optional words the retrieved code should contain, one per line. */
    @Column(columnDefinition = "TEXT")
    private String keywords;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
