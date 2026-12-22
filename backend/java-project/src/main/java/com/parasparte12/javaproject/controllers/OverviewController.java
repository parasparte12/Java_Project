package com.parasparte12.javaproject.controllers;

import java.util.UUID;

import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.parasparte12.javaproject.dto.OverviewResponse;
import com.parasparte12.javaproject.exceptions.BadRequestException;
import com.parasparte12.javaproject.security.CurrentUser;
import com.parasparte12.javaproject.services.overview.RepoOverviewService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/repos/{repoId}/overview")
@RequiredArgsConstructor
public class OverviewController {

    private static final String QUEUE_FULL_MESSAGE = "Too many background jobs are waiting. Please try again in a minute.";

    private final CurrentUser currentUser;
    private final RepoOverviewService overviewService;

    @GetMapping
    public OverviewResponse get(@PathVariable UUID repoId) {
        UUID userId = currentUser.require().getId();
        return overviewService.get(repoId, userId);
    }

    /** Starts generating the overview in the background (the local model can take a minute or more). */
    @PostMapping
    public ResponseEntity<OverviewResponse> generate(@PathVariable UUID repoId) {
        UUID userId = currentUser.require().getId();
        OverviewResponse started = overviewService.start(repoId, userId);
        try {
            overviewService.generateAsync(repoId, userId);
        } catch (TaskRejectedException ex) {
            overviewService.finishFailed(repoId, QUEUE_FULL_MESSAGE);
            throw new BadRequestException(QUEUE_FULL_MESSAGE);
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(started);
    }
}
