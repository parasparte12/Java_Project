package com.parasparte12.javaproject.services.indexing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import com.parasparte12.javaproject.entity.IndexStatus;
import com.parasparte12.javaproject.entity.IndexedFile;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.exceptions.BadRequestException;
import com.parasparte12.javaproject.exceptions.NotFoundException;
import com.parasparte12.javaproject.repository.IndexedFileRepository;
import com.parasparte12.javaproject.repository.RepositoryRepository;
import com.parasparte12.javaproject.services.UserService;
import com.parasparte12.javaproject.services.github.GitHubRateLimiter;
import com.parasparte12.javaproject.services.github.GithubApiClient;
import com.parasparte12.javaproject.services.indexing.IndexStateWriter.FileRecord;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Builds the vector index of a repository.
 *
 * <p>Safe re-index: every run tags its chunks with a new run id. The repository only switches to the
 * new run after it finished successfully, and only then are the old chunks deleted. A failed run deletes
 * its own chunks and leaves the previous index untouched, so chat keeps working.
 *
 * <p>Incremental sync: the index remembers the commit and each file's blob SHA ({@code indexed_files}).
 * A sync compares them with one GitHub tree call and embeds only added and changed files. Its chunks get
 * their own run id and are moved into the live run in one transaction at the end, so a failed sync also
 * leaves the previous index untouched. Without a stored file list, a sync does a full re-index.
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
    private final VectorChunkStore vectorChunkStore;
    private final IndexedFileRepository indexedFileRepository;
    private final IndexStateWriter indexStateWriter;
    private final ChunkBatchWriter chunkBatchWriter;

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

    /** Full rebuild. Runs on the "indexingExecutor" thread pool (see AsyncConfig), so the HTTP call returns immediately. */
    @Async("indexingExecutor")
    public void indexAsync(UUID repoId, UUID userId) {
        runSafely(repoId, runId -> doIndex(repoId, userId, runId));
    }

    /** Incremental update: only added, changed and removed files. Same thread pool and safety rules as a full run. */
    @Async("indexingExecutor")
    public void syncAsync(UUID repoId, UUID userId) {
        runSafely(repoId, runId -> doSync(repoId, userId, runId));
    }

    private void runSafely(UUID repoId, Consumer<String> job) {
        String runId = UUID.randomUUID().toString();
        try {
            job.accept(runId);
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

        String commitSha = githubApiClient.getHeadCommitSha(
                token, repo.getOwner(), repo.getName(), repo.getDefaultBranch());
        Map<String, String> files = loadTree(token, repo, commitSha).blobShas();

        EmbedResult result = embedFiles(repo, token, runId, files);
        if (!files.isEmpty() && result.totalChunks() == 0) {
            // Every file failed (for example a GitHub rate limit): do not replace a working index with nothing.
            throw new IllegalStateException("No code chunks could be created from " + files.size() + " files");
        }

        indexStateWriter.activateFullRun(repoId, runId, commitSha,
                files.size(), result.processed(), result.totalChunks(), result.embedded(), result.skipped());
        deleteOldChunks(repoId, runId);
        log.info("Indexed {} files ({} chunks) for {}", result.embedded().size(), result.totalChunks(),
                repo.getFullName());
        logSkipped(repo, result.skipped());
    }

    private void doSync(UUID repoId, UUID userId, String runId) {
        Repository repo = repositoryRepository.findById(repoId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));
        List<IndexedFile> indexedRows = indexedFileRepository.findByRepositoryId(repoId);

        if (repo.getIndexedAt() == null || repo.getActiveIndexRunId() == null
                || repo.getLastIndexedCommitSha() == null || indexedRows.isEmpty()) {
            // Indexed before change tracking existed (or never indexed): build everything once to fill the file list.
            log.info("No stored file list for {}, so this sync is a full re-index", repo.getFullName());
            doIndex(repoId, userId, runId);
            return;
        }

        String token = userService.decryptAccessToken(userService.requiredUser(userId));
        String commitSha = githubApiClient.getHeadCommitSha(
                token, repo.getOwner(), repo.getName(), repo.getDefaultBranch());
        if (commitSha.equals(repo.getLastIndexedCommitSha())) {
            indexStateWriter.markUpToDate(repoId);
            log.info("Sync of {}: already at commit {}", repo.getFullName(), commitSha);
            return;
        }

        RepoTreeFiles tree = loadTree(token, repo, commitSha);
        Map<String, String> indexedShas = new LinkedHashMap<>();
        indexedRows.forEach(row -> indexedShas.put(row.getPath(), row.getBlobSha()));
        IndexDiff diff = IndexDiff.between(tree.blobShas(), indexedShas);

        List<String> removed = diff.removed();
        if (tree.truncated() && !removed.isEmpty()) {
            // A cut-off tree does not list every file, so "missing" does not mean "deleted".
            log.warn("GitHub tree of {} is truncated; keeping {} files that were not listed", repo.getFullName(),
                    removed.size());
            removed = List.of();
        }

        Map<String, String> toEmbed = new LinkedHashMap<>();
        diff.filesToEmbed().forEach(path -> toEmbed.put(path, tree.blobShas().get(path)));
        EmbedResult result = embedFiles(repo, token, runId, toEmbed);
        if (!toEmbed.isEmpty() && result.embedded().isEmpty()) {
            throw new IllegalStateException("None of the " + toEmbed.size() + " changed files could be indexed: "
                    + result.skipped().values().stream().findFirst().orElse("unknown reason"));
        }

        indexStateWriter.activateSync(repoId, runId, commitSha, result.embedded(), removed, result.skipped());
        log.info("Synced {} to {}: {} added, {} changed, {} removed, {} unchanged, {} skipped",
                repo.getFullName(), commitSha, diff.added().size(), diff.changed().size(), removed.size(),
                diff.unchanged().size(), result.skipped().size());
        logSkipped(repo, result.skipped());
    }

    private RepoTreeFiles loadTree(String token, Repository repo, String commitSha) {
        Map<String, Object> tree = githubApiClient.getRepoTree(token, repo.getOwner(), repo.getName(), commitSha);
        return RepoTreeFiles.from(tree, fileFilter, maxFileBytes);
    }

    /**
     * What one run embedded: the files that worked (with their SHA and chunk count), the files that were
     * skipped (path to reason) and the totals.
     */
    private record EmbedResult(Map<String, FileRecord> embedded, Map<String, String> skipped,
                               int processed, int totalChunks) {
    }

    /**
     * Reads and embeds the given files under {@code runId}. A file is skipped (and reported) when it cannot be
     * downloaded, looks binary, or has a chunk the vector store rejects; a file is always indexed completely
     * or not at all. A failure of the vector store itself (for example Ollama is down) stops the run.
     */
    private EmbedResult embedFiles(Repository repo, String token, String runId, Map<String, String> files) {
        UUID repoId = repo.getId();
        updateProgress(repoId, files.size(), 0, 0);

        List<Document> batch = new ArrayList<>();
        Map<String, FileRecord> embedded = new LinkedHashMap<>();
        Map<String, String> skipped = new LinkedHashMap<>();
        int processed = 0;
        int totalChunks = 0;

        for (Map.Entry<String, String> file : files.entrySet()) {
            String path = file.getKey();
            List<Document> chunks = readChunks(repo, token, runId, path, file.getValue(), skipped);
            if (chunks != null) {
                batch.addAll(chunks);
                totalChunks += chunks.size();
                embedded.put(path, new FileRecord(file.getValue(), chunks.size()));
                if (batch.size() >= VECTOR_BATCH_SIZE) {
                    skipped.putAll(chunkBatchWriter.write(batch));
                    batch.clear();
                }
            }

            processed++;
            if (processed % PROGRESS_EVERY_N_FILES == 0 || processed == files.size()) {
                updateProgress(repoId, files.size(), processed, totalChunks);
            }
            rateLimiter.pause();
        }
        skipped.putAll(chunkBatchWriter.write(batch));

        // A file with a rejected chunk is dropped completely, so it is never half indexed.
        List<String> rejected = embedded.keySet().stream().filter(skipped::containsKey).toList();
        if (!rejected.isEmpty()) {
            vectorChunkStore.deleteFilesInRun(repoId, runId, rejected);
            for (String path : rejected) {
                totalChunks -= embedded.remove(path).chunkCount();
            }
        }
        return new EmbedResult(embedded, skipped, processed, totalChunks);
    }

    /** Downloads and chunks one file; returns null (and records why) when the file is skipped. */
    private List<Document> readChunks(Repository repo, String token, String runId, String path, String blobSha,
                                      Map<String, String> skipped) {
        byte[] bytes;
        try {
            bytes = githubApiClient.getBlobBytes(token, repo.getOwner(), repo.getName(), blobSha);
        } catch (Exception ex) {
            skipped.put(path, "download failed: " + ChunkBatchWriter.reason(ex));
            return null;
        }
        FileText.Result text = FileText.decode(bytes);
        if (text.skipped()) {
            skipped.put(path, text.skipReason());
            return null;
        }
        return codeChunker.chunkFile(repo.getId().toString(), runId, path, text.text());
    }

    private static void logSkipped(Repository repo, Map<String, String> skipped) {
        if (!skipped.isEmpty()) {
            log.warn("{} files skipped in {}:\n{}", skipped.size(), repo.getFullName(),
                    String.join("\n", skipped.entrySet().stream().map(e -> e.getKey() + ": " + e.getValue()).toList()));
        }
    }

    /** After a full run is live, removes the chunks of older runs. */
    private void deleteOldChunks(UUID repoId, String runId) {
        try {
            vectorChunkStore.deleteAllExcept(repoId, runId);
        } catch (Exception ex) {
            // Not fatal: search only looks at the active run, so leftover old chunks are invisible.
            log.warn("Could not delete old chunks for repo {}: {}", repoId, ex.getMessage());
        }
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
