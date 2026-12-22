package com.parasparte12.javaproject.controllers;

import java.util.List;
import java.util.UUID;

import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.parasparte12.javaproject.dto.FreshnessResponse;
import com.parasparte12.javaproject.dto.IndexStatusResponse;
import com.parasparte12.javaproject.dto.RepositoryResponse;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.exceptions.BadRequestException;
import com.parasparte12.javaproject.security.CurrentUser;
import com.parasparte12.javaproject.services.RepoService;
import com.parasparte12.javaproject.services.indexing.IndexFreshnessService;
import com.parasparte12.javaproject.services.indexing.IndexingService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/repos")
@RequiredArgsConstructor
public class RepoController {

    private static final String QUEUE_FULL_MESSAGE = "Too many indexing jobs are waiting. Please try again in a minute.";

    private final CurrentUser currentUser;
    private final RepoService repoService;
    private final IndexingService indexingService;
    private final IndexFreshnessService freshnessService;

    @GetMapping
    public List<RepositoryResponse> list(
            @RequestParam(name = "refresh", defaultValue = "true") boolean refresh) {
        UUID userId = currentUser.require().getId();
        if (refresh) {
            return repoService.syncAndListRepo(userId);
        }
        return repoService.listStored(userId);
    }

    @GetMapping("/{id}")
    public RepositoryResponse get(@PathVariable UUID id) {
        UUID userId = currentUser.require().getId();
        return repoService.toResponse(repoService.requireOwned(id, userId));
    }

    /** Full rebuild of the index. */
    @PostMapping("/{id}/index")
    public ResponseEntity<RepositoryResponse> index(@PathVariable UUID id) {
        return startJob(id, false);
    }

    /** Incremental update: embeds only added and changed files and removes deleted ones. */
    @PostMapping("/{id}/sync")
    public ResponseEntity<RepositoryResponse> sync(@PathVariable UUID id) {
        return startJob(id, true);
    }

    /** Whether the index is behind the default branch on GitHub (cached for a short time). */
    @GetMapping("/{id}/freshness")
    public FreshnessResponse freshness(@PathVariable UUID id) {
        UUID userId = currentUser.require().getId();
        return freshnessService.check(id, userId);
    }

    private ResponseEntity<RepositoryResponse> startJob(UUID id, boolean incremental) {
        UUID userId = currentUser.require().getId();
        Repository repo = indexingService.startIndexing(id, userId); // validates + sets INDEXING
        try {
            if (incremental) {                                       // background thread does the work
                indexingService.syncAsync(id, userId);
            } else {
                indexingService.indexAsync(id, userId);
            }
        } catch (TaskRejectedException ex) {
            // The indexing queue is full: undo the INDEXING flag so the repo does not stay stuck.
            indexingService.finishFailedRun(id, null, QUEUE_FULL_MESSAGE);
            throw new BadRequestException(QUEUE_FULL_MESSAGE);
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(repoService.toResponse(repo));
    }

    @GetMapping("/{id}/status")
    public IndexStatusResponse status(@PathVariable UUID id) {
        UUID userId = currentUser.require().getId();
        return repoService.status(id, userId);
    }
}