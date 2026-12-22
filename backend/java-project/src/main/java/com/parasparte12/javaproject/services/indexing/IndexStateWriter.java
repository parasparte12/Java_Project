package com.parasparte12.javaproject.services.indexing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.parasparte12.javaproject.entity.IndexStatus;
import com.parasparte12.javaproject.entity.IndexedFile;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.exceptions.NotFoundException;
import com.parasparte12.javaproject.repository.IndexedFileRepository;
import com.parasparte12.javaproject.repository.RepositoryRepository;

import lombok.RequiredArgsConstructor;

/**
 * Makes the result of an indexing run live. Each method runs in one database transaction, so the
 * repository row, its file list and (for a sync) the chunk swap change together or not at all.
 */
@Component
@RequiredArgsConstructor
public class IndexStateWriter {

    /** What was indexed for one file. */
    public record FileRecord(String blobSha, int chunkCount) {
    }

    /** At most this many skipped files are listed on the repository; the count is always exact. */
    static final int MAX_LISTED_SKIPPED_FILES = 50;

    private final RepositoryRepository repositoryRepository;
    private final IndexedFileRepository indexedFileRepository;
    private final VectorChunkStore vectorChunkStore;

    /** Full run: switches the repository to the new run and replaces its whole file list. */
    @Transactional
    public void activateFullRun(UUID repoId, String runId, String commitSha,
                                int totalFiles, int processedFiles, int totalChunks,
                                Map<String, FileRecord> files, Map<String, String> skipped) {
        Repository repo = require(repoId);
        recordSkipped(repo, skipped);
        repo.setActiveIndexRunId(runId);
        repo.setLastIndexedCommitSha(commitSha);
        repo.setFilesTotal(totalFiles);
        repo.setFilesProcessed(processedFiles);
        repo.setChunkCount(totalChunks);
        markReady(repo);

        indexedFileRepository.deleteAllForRepository(repoId);
        List<IndexedFile> rows = new ArrayList<>(files.size());
        files.forEach((path, file) -> rows.add(newRow(repoId, path, file)));
        indexedFileRepository.saveAll(rows);
    }

    /**
     * Sync: the new chunks (written under {@code syncRunId}) replace the old chunks of the same files.
     * Old chunks are deleted and the new ones moved into the live run in the same transaction,
     * so search never sees a file twice or not at all.
     *
     * @param embedded files that were read and embedded in this sync (added and changed)
     * @param removed  files that are gone from GitHub; their chunks and rows are deleted
     * @param skipped  files of this sync that could not be indexed (path to reason); their old version stays
     */
    @Transactional
    public void activateSync(UUID repoId, String syncRunId, String commitSha,
                             Map<String, FileRecord> embedded, List<String> removed, Map<String, String> skipped) {
        Repository repo = require(repoId);
        recordSkipped(repo, skipped);
        String liveRunId = repo.getActiveIndexRunId();

        List<String> replacedPaths = new ArrayList<>(embedded.keySet());
        replacedPaths.addAll(removed);
        vectorChunkStore.deleteFilesInRun(repoId, liveRunId, replacedPaths);
        vectorChunkStore.moveRun(repoId, syncRunId, liveRunId);

        Map<String, IndexedFile> rowsByPath = new HashMap<>();
        indexedFileRepository.findByRepositoryId(repoId).forEach(row -> rowsByPath.put(row.getPath(), row));

        List<IndexedFile> gone = removed.stream().map(rowsByPath::remove).filter(row -> row != null).toList();
        indexedFileRepository.deleteAll(gone);

        List<IndexedFile> upserts = new ArrayList<>(embedded.size());
        embedded.forEach((path, file) -> {
            IndexedFile row = rowsByPath.get(path);
            if (row == null) {
                row = newRow(repoId, path, file);
                rowsByPath.put(path, row);
            } else {
                row.setBlobSha(file.blobSha());
                row.setChunkCount(file.chunkCount());
            }
            upserts.add(row);
        });
        indexedFileRepository.saveAll(upserts);

        repo.setLastIndexedCommitSha(commitSha);
        repo.setFilesTotal(rowsByPath.size());
        repo.setFilesProcessed(rowsByPath.size());
        repo.setChunkCount(vectorChunkStore.countRun(repoId, liveRunId));
        markReady(repo);
    }

    /** Sync found no new commit: back to READY without touching the index. */
    @Transactional
    public void markUpToDate(UUID repoId) {
        Repository repo = require(repoId);
        int files = (int) indexedFileRepository.countByRepositoryId(repoId);
        repo.setFilesTotal(files);
        repo.setFilesProcessed(files);
        repo.setIndexStatus(IndexStatus.READY);
        repo.setErrorMessage(null);
        repo.setUpdatedAt(Instant.now());
        repositoryRepository.save(repo);
    }

    /** Keeps the count and a capped "path: reason" list, so the card can show what was skipped and why. */
    static void recordSkipped(Repository repo, Map<String, String> skipped) {
        repo.setFilesSkipped(skipped.size());
        if (skipped.isEmpty()) {
            repo.setSkippedFiles(null);
            return;
        }
        StringBuilder lines = new StringBuilder();
        skipped.entrySet().stream().limit(MAX_LISTED_SKIPPED_FILES)
                .forEach(entry -> lines.append(entry.getKey()).append(": ").append(entry.getValue()).append('\n'));
        if (skipped.size() > MAX_LISTED_SKIPPED_FILES) {
            lines.append("... and ").append(skipped.size() - MAX_LISTED_SKIPPED_FILES).append(" more\n");
        }
        repo.setSkippedFiles(lines.toString().strip());
    }

    private void markReady(Repository repo) {
        Instant now = Instant.now();
        repo.setIndexStatus(IndexStatus.READY);
        repo.setIndexedAt(now);
        repo.setErrorMessage(null);
        repo.setUpdatedAt(now);
        repositoryRepository.save(repo);
    }

    private Repository require(UUID repoId) {
        return repositoryRepository.findById(repoId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));
    }

    private static IndexedFile newRow(UUID repoId, String path, FileRecord file) {
        return IndexedFile.builder()
                .repositoryId(repoId)
                .path(path)
                .blobSha(file.blobSha())
                .chunkCount(file.chunkCount())
                .build();
    }
}
