package com.parasparte12.javaproject.services.indexing;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * When the app starts, no indexing job can be running yet, so any repository still marked
 * INDEXING was interrupted by a restart. This listener lets the user retry it.
 */
@Component
@RequiredArgsConstructor
public class IndexRecoveryListener {

    private final IndexingService indexingService;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        indexingService.recoverInterruptedRuns();
    }
}
