package com.parasparte12.javaproject.services.overview;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** On startup, ends overview jobs that a restart interrupted, so the user can generate again. */
@Component
@RequiredArgsConstructor
public class OverviewRecoveryListener {

    private final RepoOverviewService overviewService;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        overviewService.recoverInterruptedRuns();
    }
}
