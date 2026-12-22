package com.parasparte12.javaproject.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "repositories", uniqueConstraints = @UniqueConstraint(columnNames = { "user_id", "github_repo_id" }))
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class Repository {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "github_repo_id", nullable = false)
    private Long githubRepoId;

    @Column(nullable = false, length = 100)
    private String owner;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "full_name", nullable = false, length = 300)
    private String fullName;

    @Column(name = "is_private", nullable = false)
    private boolean isPrivate;

    @Column(name = "default_branch", nullable = false, length = 100)
    private String defaultBranch;

    @Column(length = 100)
    private String language;

    @Column(name = "html_url", length = 500)
    private String htmlUrl;

    @Column(length = 1000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "index_status", nullable = false, length = 30)
    @Builder.Default
    private IndexStatus indexStatus = IndexStatus.PENDING;

    @Column(name = "indexed_at")
    private Instant indexedAt;

    @Column(name = "chunk_count", nullable = false)
    @Builder.Default
    private int chunkCount = 0;

    @Column(name = "files_total", nullable = false)
    @Builder.Default
    private int filesTotal = 0;

    @Column(name = "files_processed", nullable = false)
    @Builder.Default
    private int filesProcessed = 0;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    /**
     * Id of the indexing run whose chunks are live in the vector store.
     * Null for indexes built before run ids existed; those chunks are still searchable.
     */
    @Column(name = "active_index_run_id", length = 36)
    private String activeIndexRunId;

    /**
     * Commit the live index was built from. Null for indexes built before change tracking existed;
     * the next "Update index" then does a full re-index and fills it in.
     */
    @Column(name = "last_indexed_commit_sha", length = 64)
    private String lastIndexedCommitSha;

    /** Files the last successful run could not index (binary, unreadable or rejected by the store). */
    @Column(name = "files_skipped")
    private Integer filesSkipped;

    /** One "path: reason" line per skipped file of the last successful run, capped in length. */
    @Column(name = "skipped_files", columnDefinition = "TEXT")
    private String skippedFiles;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * True when chat can use this repository: it is READY, or it is being re-indexed
     * and the previous index (indexedAt is set) is still in place.
     */
    public boolean hasSearchableIndex() {
        return indexStatus == IndexStatus.READY
                || (indexStatus == IndexStatus.INDEXING && indexedAt != null);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
        if (indexStatus == null) {
            indexStatus = IndexStatus.PENDING;
        }
    }
}