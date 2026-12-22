package com.parasparte12.javaproject.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Whether the index of a repository still matches its default branch on GitHub.
 *
 * @param changedFiles added + changed + removed indexable files; null when not known
 * @param checkedAt    when GitHub was asked (results are cached for a short time)
 */
public record FreshnessResponse(
        UUID repositoryId,
        Status status,
        String indexedCommitSha,
        String headCommitSha,
        Integer changedFiles,
        Instant checkedAt,
        String message) {

    public enum Status {
        /** The index was built from the latest commit. */
        UP_TO_DATE,
        /** There are newer commits; "Update index" can catch up. */
        BEHIND,
        /** Indexed before change tracking existed; the first update is a full re-index. */
        UNTRACKED,
        /** No usable index yet. */
        NOT_INDEXED,
        /** An indexing run is in progress. */
        INDEXING,
        /** GitHub could not be asked right now. */
        UNKNOWN
    }
}
