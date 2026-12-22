package com.parasparte12.javaproject.services.indexing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import com.parasparte12.javaproject.entity.IndexStatus;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.exceptions.BadRequestException;
import com.parasparte12.javaproject.exceptions.NotFoundException;
import com.parasparte12.javaproject.repository.RepositoryRepository;
import com.parasparte12.javaproject.services.UserService;
import com.parasparte12.javaproject.services.github.GitHubRateLimiter;
import com.parasparte12.javaproject.services.github.GithubApiClient;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Builds the vector index of a repository.
 *
 * <p>Safe re-index: every run tags its chunks with a new run id. The repository only switches to the
 * new run after it finished successfully, and only then are the old chunks deleted. A failed run deletes
 * its own chunks and leaves the previous index untouched, so chat keeps working.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class IndexingService {

    static final String INTERRUPTED_MESSAGE = "Indexing was interrupted by a restart";

    private static final int VECTOR_BATCH_SIZE = 32;
    private static final int PROGRESS_EVERY_N_FILES = 5;
    private static final int MAX_ERROR_LENGTH = 2000;

    private final RepositoryRepository repositoryRepository;
    private final UserService userService;
    private final GithubApiClient githubApiClient;
    private final CodeFileFilter fileFilter;
    private final CodeChunker codeChunker;
    private final GitHubRateLimiter rateLimiter;
    private final VectorStore vectorStore;
    private final VectorChunkStore vectorChunkStore;

    @Value("${app.indexing.max-file-bytes:102400}")
    private long maxFileBytes;

    /** Runs on the request thread: validates and flips the repo to INDEXING (safe against double clicks). */
    public Repository startIndexing(UUID repoId, UUID userId) {
        Repository before = repositoryRepository.findByIdAndUserId(repoId, userId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));
        boolean hadWorkingIndex = before.getIndexStatus() == IndexStatus.READY;

        int claimed = repositoryRepository.claimForIndexing(repoId, userId, IndexStatus.INDEXING, Instant.now());
        if (claimed == 0) {
            throw new BadRequestException("Repository is already being indexed");
        }

        Repository repo = repositoryRepository.findById(repoId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));
        if (!hadWorkingIndex && repo.getIndexedAt() != null) {
            // A PENDING or FAILED repo has no usable old index, so chat must stay locked during this run.
            repo.setIndexedAt(null);
            repo = repositoryRepository.save(repo);
        }
        return repo;
    }

    /** Runs on the "indexingExecutor" thread pool (see AsyncConfig), so the HTTP call returns immediately. */
    @Async("indexingExecutor")
    public void indexAsync(UUID repoId, UUID userId) {
        String runId = UUID.randomUUID().toString();
        try {
            doIndex(repoId, userId, runId);
        } catch (Exception ex) {
            log.error("Indexing run {} failed for repo {}", runId, repoId, ex);
            finishFailedRun(repoId, runId, ex.getMessage());
        }
    }

    /**
     * On startup no indexing thread is running, so any repo still marked INDEXING was interrupted.
     * Its unfinished chunks are removed and it gets the same treatment as a failed run.
     */
    public void recoverInterruptedRuns() {
        for (Repository repo : repositoryRepository.findByIndexStatus(IndexStatus.INDEXING)) {
            try {
                vectorChunkStore.deleteUnfinishedRuns(repo.getId(), repo.getActiveIndexRunId());
                finishFailedRun(repo.getId(), null, INTERRUPTED_MESSAGE);
                log.warn("Recovered interrupted indexing for {}", repo.getFullName());
            } catch (Exception ex) {
                log.error("Could not recover interrupted indexing for {}", repo.getFullName(), ex);
            }
        }
    }

    /**
     * Ends a run that did not succeed. If the previous index still has chunks, the repo goes back to
     * READY (with the error kept as "last re-index failed"); otherwise it becomes FAILED.
     *
     * @param runId the failed run whose chunks should be deleted, or null if it created none
     */
    public void finishFailedRun(UUID repoId, String runId, String message) {
        if (runId != null) {
            try {
                vectorChunkStore.deleteRun(repoId, runId);
            } catch (Exception ex) {
                // Not fatal: chunks of an inactive run are never searched, and the next good run removes them.
                log.warn("Could not delete chunks of failed run {}: {}", runId, ex.getMessage());
            }
        }

        repositoryRepository.findById(repoId).ifPresent(repo -> {
            int liveChunks = vectorChunkStore.countRun(repoId, repo.getActiveIndexRunId());
            if (liveChunks > 0) {
                repo.setIndexStatus(IndexStatus.READY);
                repo.setChunkCount(liveChunks);
            } else {
                repo.setIndexStatus(IndexStatus.FAILED);
            }
            repo.setErrorMessage(truncate(message == null ? "Unknown error" : message));
            repo.setUpdatedAt(Instant.now());
            repositoryRepository.save(repo);
        });
    }

    private void doIndex(UUID repoId, UUID userId, String runId) {
        Repository repo = repositoryRepository.findById(repoId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));
        String token = userService.decryptAccessToken(userService.requiredUser(userId));

        Map<String, Object> tree = githubApiClient.getRepoTree(
                token, repo.getOwner(), repo.getName(), repo.getDefaultBranch());
        List<String> filePaths = listIndexableFiles(tree);

        updateProgress(repoId, filePaths.size(), 0, 0);

        List<Document> batch = new ArrayList<>();
        int processed = 0;
        int totalChunks = 0;

        for (String path : filePaths) {
            try {
                String content = githubApiClient.getFileContent(
                        token, repo.getOwner(), repo.getName(), path);
                List<Document> chunks = codeChunker.chunkFile(repoId.toString(), runId, path, content);
                batch.addAll(chunks);
                totalChunks += chunks.size();
                if (batch.size() >= VECTOR_BATCH_SIZE) {
                    vectorStore.add(batch);
                    batch.clear();
                }
            } catch (Exception ex) {
                log.warn("Skipping file {} in {}: {}", path, repo.getFullName(), ex.getMessage());
            }

            processed++;
            if (processed % PROGRESS_EVERY_N_FILES == 0 || processed == filePaths.size()) {
                updateProgress(repoId, filePaths.size(), processed, totalChunks);
            }
            rateLimiter.pause();
        }

        if (!batch.isEmpty()) {
            vectorStore.add(batch);
        }

        if (!filePaths.isEmpty() && totalChunks == 0) {
            // Every file failed (for example a GitHub rate limit): do not replace a working index with nothing.
            throw new IllegalStateException("No code chunks could be created from " + filePaths.size() + " files");
        }

        activateRun(repoId, runId, filePaths.size(), processed, totalChunks);
        log.info("Indexed {} files ({} chunks) for {}", processed, totalChunks, repo.getFullName());
    }

    /** Switches the repository to the new run first, then removes the old chunks. */
    private void activateRun(UUID repoId, String runId, int totalFiles, int processedFiles, int totalChunks) {
        repositoryRepository.findById(repoId).ifPresent(repo -> {
            repo.setIndexStatus(IndexStatus.READY);
            repo.setActiveIndexRunId(runId);
            repo.setFilesTotal(totalFiles);
            repo.setFilesProcessed(processedFiles);
            repo.setChunkCount(totalChunks);
            repo.setIndexedAt(Instant.now());
            repo.setErrorMessage(null);
            repo.setUpdatedAt(Instant.now());
            repositoryRepository.save(repo);
        });

        try {
            vectorChunkStore.deleteAllExcept(repoId, runId);
        } catch (Exception ex) {
            // Not fatal: search only looks at the active run, so leftover old chunks are invisible.
            log.warn("Could not delete old chunks for repo {}: {}", repoId, ex.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private List<String> listIndexableFiles(Map<String, Object> tree) {
        if (tree == null || tree.get("tree") == null) {
            return List.of();
        }

        List<Map<String, Object>> entries = (List<Map<String, Object>>) tree.get("tree");
        return entries.stream()
                .filter(entry -> "blob".equals(String.valueOf(entry.get("type"))))
                .filter(entry -> {
                    String path = String.valueOf(entry.get("path"));
                    long size = entry.get("size") instanceof Number n ? n.longValue() : 0L;
                    return fileFilter.isEligible(path, size, maxFileBytes);
                })
                .map(entry -> String.valueOf(entry.get("path")))
                .toList();
    }

    private void updateProgress(UUID repoId, int total, int processed, int chunks) {
        repositoryRepository.findById(repoId).ifPresent(repo -> {
            repo.setFilesTotal(total);
            repo.setFilesProcessed(processed);
            repo.setChunkCount(chunks);
            repo.setUpdatedAt(Instant.now());
            repositoryRepository.save(repo);
        });
    }

    private static String truncate(String message) {
        return message.length() > MAX_ERROR_LENGTH ? message.substring(0, MAX_ERROR_LENGTH) : message;
    }
}
