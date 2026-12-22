package com.parasparte12.javaproject.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The generated overview of one repository, plus the state of the job that generates it.
 * Every content column is nullable: a row exists as soon as generation was requested once.
 * A failed run only sets {@code lastError}; the previous content stays.
 */
@Entity
@Table(name = "repo_overviews", uniqueConstraints = @UniqueConstraint(columnNames = { "repository_id" }))
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class RepoOverview {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "repository_id", nullable = false)
    private UUID repositoryId;

    /** True while a generation job runs. Set by one atomic update, so a double click cannot start two jobs. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean running = false;

    /** Commit the overview was made from; compared with the index to show "out of date". */
    @Column(name = "commit_sha", length = 64)
    private String commitSha;

    /** {@code RepoFacts} as JSON. */
    @Column(name = "facts_json", columnDefinition = "TEXT")
    private String factsJson;

    @Column(columnDefinition = "TEXT")
    private String summary;

    /** Validated Mermaid text, or null when the model's diagram was rejected. */
    @Column(columnDefinition = "TEXT")
    private String mermaid;

    /** Why the model's diagram was rejected, shown next to the plain module list. */
    @Column(name = "diagram_problem", length = 300)
    private String diagramProblem;

    @Column(name = "generated_at")
    private Instant generatedAt;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
