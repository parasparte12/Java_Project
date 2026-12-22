package com.parasparte12.javaproject.services.overview;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import com.parasparte12.javaproject.dto.OverviewResponse;
import com.parasparte12.javaproject.entity.RepoOverview;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.exceptions.BadRequestException;
import com.parasparte12.javaproject.exceptions.NotFoundException;
import com.parasparte12.javaproject.repository.RepoOverviewRepository;
import com.parasparte12.javaproject.repository.RepositoryRepository;
import com.parasparte12.javaproject.services.UserService;
import com.parasparte12.javaproject.services.github.GithubApiClient;
import com.parasparte12.javaproject.services.indexing.FileText;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * Generates the repository overview on demand, as a background job.
 *
 * <p>Facts come from one GitHub tree call and plain code ({@link RepoFactsCollector}); the local model only
 * writes the summary and the diagram from those facts and the README. Safety rules as for indexing: one
 * atomic claim prevents two jobs, a failed run keeps the previous overview, and a run interrupted by a
 * restart is ended on the next start.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RepoOverviewService {

    static final String INTERRUPTED_MESSAGE = "Overview generation was interrupted by a restart";
    private static final int MAX_ERROR_LENGTH = 2000;

    private final RepoOverviewRepository overviewRepository;
    private final RepositoryRepository repositoryRepository;
    private final UserService userService;
    private final GithubApiClient githubApiClient;
    private final OverviewWriter overviewWriter;
    private final JsonMapper jsonMapper;

    public OverviewResponse get(UUID repoId, UUID userId) {
        Repository repo = requireOwned(repoId, userId);
        return toResponse(repo, overviewRepository.findByRepositoryId(repoId).orElse(null));
    }

    /** Runs on the request thread: validates and marks the overview as running (safe against double clicks). */
    public OverviewResponse start(UUID repoId, UUID userId) {
        Repository repo = requireOwned(repoId, userId);
        if (!repo.hasSearchableIndex()) {
            throw new BadRequestException("Index the repository before generating an overview");
        }
        ensureRow(repoId);
        if (overviewRepository.claim(repoId, Instant.now()) == 0) {
            throw new BadRequestException("An overview is already being generated");
        }
        return get(repoId, userId);
    }

    /** Runs on the small indexing thread pool, so the HTTP call returns at once. */
    @Async("indexingExecutor")
    public void generateAsync(UUID repoId, UUID userId) {
        try {
            generate(repoId, userId);
        } catch (Exception ex) {
            log.error("Overview generation failed for repo {}", repoId, ex);
            finishFailed(repoId, ex.getMessage());
        }
    }

    void generate(UUID repoId, UUID userId) {
        Repository repo = repositoryRepository.findById(repoId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));
        String token = userService.decryptAccessToken(userService.requiredUser(userId));

        // The facts describe the indexed commit, so "out of date" can be shown when the index moves on.
        String commitSha = repo.getLastIndexedCommitSha() != null
                ? repo.getLastIndexedCommitSha()
                : githubApiClient.getHeadCommitSha(token, repo.getOwner(), repo.getName(), repo.getDefaultBranch());
        Map<String, String> blobShas = blobShas(
                githubApiClient.getRepoTree(token, repo.getOwner(), repo.getName(), commitSha));
        RepoFacts facts = RepoFactsCollector.collect(new ArrayList<>(blobShas.keySet()));
        String readme = facts.readmePath() == null ? "" : readText(token, repo, blobShas.get(facts.readmePath()));

        OverviewPrompt.Parsed parsed = OverviewPrompt.parse(
                overviewWriter.write(OverviewPrompt.userPrompt(repo.getFullName(), facts, readme)));
        MermaidValidator.Result diagram = MermaidValidator.validate(parsed.mermaid());

        RepoOverview overview = overviewRepository.findByRepositoryId(repoId)
                .orElseThrow(() -> new IllegalStateException("Overview row is missing"));
        overview.setCommitSha(commitSha);
        overview.setFactsJson(jsonMapper.writeValueAsString(facts));
        overview.setSummary(parsed.summary().isBlank() ? null : parsed.summary());
        overview.setMermaid(diagram.diagram());
        overview.setDiagramProblem(diagram.problem());
        overview.setGeneratedAt(Instant.now());
        overview.setRunning(false);
        overview.setLastError(null);
        overview.setUpdatedAt(Instant.now());
        overviewRepository.save(overview);
        log.info("Overview generated for {} at {} (diagram {})", repo.getFullName(), commitSha,
                diagram.valid() ? "accepted" : "rejected: " + diagram.problem());
    }

    /** Ends a run that did not succeed: the previous overview stays, the error is shown next to it. */
    public void finishFailed(UUID repoId, String message) {
        overviewRepository.findByRepositoryId(repoId).ifPresent(overview -> {
            String text = message == null || message.isBlank() ? "Unknown error" : message;
            overview.setRunning(false);
            overview.setLastError(text.length() > MAX_ERROR_LENGTH ? text.substring(0, MAX_ERROR_LENGTH) : text);
            overview.setUpdatedAt(Instant.now());
            overviewRepository.save(overview);
        });
    }

    /** On startup no job can be running, so a row still marked as running was interrupted. */
    public void recoverInterruptedRuns() {
        for (RepoOverview overview : overviewRepository.findByRunningTrue()) {
            finishFailed(overview.getRepositoryId(), INTERRUPTED_MESSAGE);
            log.warn("Recovered interrupted overview generation for repo {}", overview.getRepositoryId());
        }
    }

    private void ensureRow(UUID repoId) {
        if (overviewRepository.findByRepositoryId(repoId).isPresent()) {
            return;
        }
        try {
            overviewRepository.save(RepoOverview.builder().repositoryId(repoId).updatedAt(Instant.now()).build());
        } catch (DataIntegrityViolationException ex) {
            // Another request created it at the same moment; the claim below decides who runs.
        }
    }

    private String readText(String token, Repository repo, String blobSha) {
        try {
            FileText.Result text = FileText.decode(
                    githubApiClient.getBlobBytes(token, repo.getOwner(), repo.getName(), blobSha));
            return text.skipped() ? "" : text.text();
        } catch (Exception ex) {
            log.warn("Could not read the README of {}: {}", repo.getFullName(), ex.getMessage());
            return "";
        }
    }

    private static Map<String, String> blobShas(Map<String, Object> tree) {
        Map<String, String> files = new HashMap<>();
        if (tree != null && tree.get("tree") instanceof List<?> entries) {
            for (Object item : entries) {
                if (item instanceof Map<?, ?> entry && "blob".equals(String.valueOf(entry.get("type")))
                        && entry.get("path") != null && entry.get("sha") != null) {
                    files.put(entry.get("path").toString(), entry.get("sha").toString());
                }
            }
        }
        return files;
    }

    private Repository requireOwned(UUID repoId, UUID userId) {
        return repositoryRepository.findByIdAndUserId(repoId, userId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));
    }

    private OverviewResponse toResponse(Repository repo, RepoOverview overview) {
        String indexedSha = repo.getLastIndexedCommitSha();
        if (overview == null) {
            return new OverviewResponse(repo.getId(), "NONE", null, null, null, null, null, indexedSha,
                    false, null, null);
        }
        String status = overview.isRunning() ? "RUNNING" : overview.getGeneratedAt() != null ? "READY" : "NONE";
        boolean outOfDate = overview.getGeneratedAt() != null && overview.getCommitSha() != null
                && indexedSha != null && !overview.getCommitSha().equals(indexedSha);
        return new OverviewResponse(repo.getId(), status, readFacts(overview.getFactsJson()), overview.getSummary(),
                overview.getMermaid(), overview.getDiagramProblem(), overview.getCommitSha(), indexedSha, outOfDate,
                overview.getGeneratedAt(), overview.getLastError());
    }

    private RepoFacts readFacts(String json) {
        if (json == null) {
            return null;
        }
        try {
            return jsonMapper.readValue(json, RepoFacts.class);
        } catch (Exception ex) {
            log.warn("Stored overview facts could not be read: {}", ex.getMessage());
            return null;
        }
    }
}
