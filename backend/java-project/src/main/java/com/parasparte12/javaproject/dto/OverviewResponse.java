package com.parasparte12.javaproject.dto;

import java.time.Instant;
import java.util.UUID;

import com.parasparte12.javaproject.services.overview.RepoFacts;

/**
 * The overview of a repository for the frontend.
 *
 * @param status         NONE (never generated), RUNNING (a job is running) or READY
 * @param facts          collected by code; null before the first successful run
 * @param mermaid        validated diagram text, or null (then show the module list)
 * @param diagramProblem why the model's diagram was not used, or null
 * @param outOfDate      true when the index has moved to a newer commit than the overview
 * @param lastError      error of the last failed run (the previous overview is still shown), or null
 */
public record OverviewResponse(
        UUID repositoryId,
        String status,
        RepoFacts facts,
        String summary,
        String mermaid,
        String diagramProblem,
        String commitSha,
        String indexedCommitSha,
        boolean outOfDate,
        Instant generatedAt,
        String lastError) {
}
