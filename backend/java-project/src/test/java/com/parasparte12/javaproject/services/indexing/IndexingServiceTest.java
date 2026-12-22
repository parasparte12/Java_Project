package com.parasparte12.javaproject.services.indexing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.ResourceAccessException;

import com.parasparte12.javaproject.entity.IndexStatus;
import com.parasparte12.javaproject.entity.IndexedFile;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.entity.User;
import com.parasparte12.javaproject.exceptions.BadRequestException;
import com.parasparte12.javaproject.repository.IndexedFileRepository;
import com.parasparte12.javaproject.repository.RepositoryRepository;
import com.parasparte12.javaproject.services.UserService;
import com.parasparte12.javaproject.services.ai.RagSettings;
import com.parasparte12.javaproject.services.github.GitHubRateLimiter;
import com.parasparte12.javaproject.services.github.GithubApiClient;

/** Unit tests with fakes (mocks) for GitHub, the vector store and the database: no Postgres or Ollama needed. */
@ExtendWith(MockitoExtension.class)
class IndexingServiceTest {

    private static final String OLD_RUN = "old-run";
    private static final String HEAD = "sha-2";

    @Mock private RepositoryRepository repositoryRepository;
    @Mock private UserService userService;
    @Mock private GithubApiClient githubApiClient;
    @Mock private GitHubRateLimiter rateLimiter;
    @Mock private VectorStore vectorStore;
    @Mock private VectorChunkStore vectorChunkStore;
    @Mock private IndexedFileRepository indexedFileRepository;

    private final UUID repoId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private IndexingService service;
    private Repository repo;

    @BeforeEach
    void setUp() {
        CodeFileFilter fileFilter = new CodeFileFilter();
        CodeChunker chunker = new CodeChunker(800, 100, fileFilter);
        IndexStateWriter writer = new IndexStateWriter(repositoryRepository, indexedFileRepository, vectorChunkStore);
        service = new IndexingService(repositoryRepository, userService, githubApiClient, fileFilter,
                chunker, rateLimiter, vectorChunkStore, indexedFileRepository, writer, new ChunkBatchWriter(vectorStore));
        ReflectionTestUtils.setField(service, "maxFileBytes", 102_400L);

        // A repository that already has a working index and is now being re-indexed.
        repo = Repository.builder()
                .id(repoId).userId(userId)
                .owner("octo").name("demo").fullName("octo/demo").defaultBranch("main")
                .indexStatus(IndexStatus.INDEXING)
                .indexedAt(Instant.parse("2026-01-01T00:00:00Z"))
                .activeIndexRunId(OLD_RUN)
                .chunkCount(40)
                .build();
        lenient().when(repositoryRepository.findById(repoId)).thenReturn(Optional.of(repo));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private void givenUserToken() {
        User user = new User();
        when(userService.requiredUser(userId)).thenReturn(user);
        when(userService.decryptAccessToken(user)).thenReturn("token");
    }

    private void givenHeadCommit() {
        when(githubApiClient.getHeadCommitSha("token", "octo", "demo", "main")).thenReturn(HEAD);
    }

    private void givenTreeWithTwoFiles() {
        givenTree(Map.of("src/App.java", "a1", "README.md", "r1"));
    }

    private void givenTree(Map<String, String> shaByPath) {
        List<Map<String, Object>> entries = new ArrayList<>();
        shaByPath.forEach((path, sha) -> entries.add(Map.of("type", "blob", "path", path, "size", 100, "sha", sha)));
        when(githubApiClient.getRepoTree("token", "octo", "demo", HEAD)).thenReturn(Map.of("tree", entries));
    }

    /** The repository already has a tracked index: commit sha-1 and these files. */
    private void givenTrackedIndex(Map<String, String> shaByPath) {
        repo.setLastIndexedCommitSha("sha-1");
        List<IndexedFile> rows = new ArrayList<>();
        shaByPath.forEach((path, sha) -> rows.add(
                IndexedFile.builder().repositoryId(repoId).path(path).blobSha(sha).chunkCount(1).build()));
        when(indexedFileRepository.findByRepositoryId(repoId)).thenReturn(rows);
    }

    @Test
    void successfulRunActivatesNewRunAndOnlyThenDeletesOldChunks() {
        givenUserToken();
        givenHeadCommit();
        givenTreeWithTwoFiles();
        when(githubApiClient.getBlobBytes(eq("token"), eq("octo"), eq("demo"), anyString()))
                .thenReturn(bytes("line one\nline two\n"));

        service.indexAsync(repoId, userId);

        String newRun = repo.getActiveIndexRunId();
        assertNotNull(newRun);
        assertNotEquals(OLD_RUN, newRun);
        assertEquals(IndexStatus.READY, repo.getIndexStatus());
        assertEquals(2, repo.getChunkCount());
        assertNull(repo.getErrorMessage());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Document>> added = ArgumentCaptor.forClass(List.class);
        InOrder order = inOrder(vectorStore, vectorChunkStore);
        order.verify(vectorStore).add(added.capture());
        order.verify(vectorChunkStore).deleteAllExcept(repoId, newRun);
        added.getValue().forEach(doc -> assertEquals(newRun, doc.getMetadata().get(RagSettings.METADATA_RUN_ID)));
        verify(vectorChunkStore, never()).deleteRun(any(), any());

        // A full run also records the commit and the file list for later syncs.
        assertEquals(HEAD, repo.getLastIndexedCommitSha());
        verify(indexedFileRepository).deleteAllForRepository(repoId);
        List<IndexedFile> rows = savedRows();
        assertEquals(2, rows.size());
        assertTrue(rows.stream().anyMatch(row -> row.getPath().equals("src/App.java") && row.getBlobSha().equals("a1")));
    }

    @SuppressWarnings("unchecked")
    private List<IndexedFile> savedRows() {
        ArgumentCaptor<Iterable<IndexedFile>> saved = ArgumentCaptor.forClass(Iterable.class);
        verify(indexedFileRepository).saveAll(saved.capture());
        List<IndexedFile> rows = new ArrayList<>();
        saved.getValue().forEach(rows::add);
        return rows;
    }

    @Test
    void failedTreeFetchKeepsPreviousIndexAndReturnsToReady() {
        givenUserToken();
        givenHeadCommit();
        when(githubApiClient.getRepoTree("token", "octo", "demo", HEAD))
                .thenThrow(new IllegalStateException("GitHub is down"));
        when(vectorChunkStore.countRun(repoId, OLD_RUN)).thenReturn(40);

        service.indexAsync(repoId, userId);

        assertEquals(IndexStatus.READY, repo.getIndexStatus());
        assertEquals(OLD_RUN, repo.getActiveIndexRunId());
        assertEquals(40, repo.getChunkCount());
        assertEquals("GitHub is down", repo.getErrorMessage());
        verify(vectorStore, never()).add(any());
        verify(vectorChunkStore, never()).deleteAllExcept(any(), any());
        verify(vectorChunkStore).deleteRun(eq(repoId), anyString());
        verify(indexedFileRepository, never()).deleteAllForRepository(any());
    }

    @Test
    void runWhereEveryFileFailsDoesNotReplaceTheOldIndex() {
        givenUserToken();
        givenHeadCommit();
        givenTreeWithTwoFiles();
        when(githubApiClient.getBlobBytes(eq("token"), eq("octo"), eq("demo"), anyString()))
                .thenThrow(new IllegalStateException("rate limited"));
        when(vectorChunkStore.countRun(repoId, OLD_RUN)).thenReturn(40);

        service.indexAsync(repoId, userId);

        assertEquals(IndexStatus.READY, repo.getIndexStatus());
        assertEquals(OLD_RUN, repo.getActiveIndexRunId());
        assertTrue(repo.getErrorMessage().startsWith("No code chunks could be created"));
        verify(vectorChunkStore, never()).deleteAllExcept(any(), any());
    }

    @Test
    void failedFirstIndexMarksRepositoryFailed() {
        repo.setActiveIndexRunId(null);
        repo.setIndexedAt(null);
        givenUserToken();
        when(githubApiClient.getHeadCommitSha("token", "octo", "demo", "main"))
                .thenThrow(new IllegalStateException("Not Found"));
        when(vectorChunkStore.countRun(repoId, null)).thenReturn(0);

        service.indexAsync(repoId, userId);

        assertEquals(IndexStatus.FAILED, repo.getIndexStatus());
        assertEquals("Not Found", repo.getErrorMessage());
    }

    @Test
    void recoveryReturnsRepoWithWorkingIndexToReady() {
        when(repositoryRepository.findByIndexStatus(IndexStatus.INDEXING)).thenReturn(List.of(repo));
        when(vectorChunkStore.countRun(repoId, OLD_RUN)).thenReturn(40);

        service.recoverInterruptedRuns();

        verify(vectorChunkStore).deleteUnfinishedRuns(repoId, OLD_RUN);
        assertEquals(IndexStatus.READY, repo.getIndexStatus());
        assertEquals(IndexingService.INTERRUPTED_MESSAGE, repo.getErrorMessage());
    }

    @Test
    void recoveryMarksRepoWithoutIndexFailed() {
        repo.setActiveIndexRunId(null);
        when(repositoryRepository.findByIndexStatus(IndexStatus.INDEXING)).thenReturn(List.of(repo));
        when(vectorChunkStore.countRun(repoId, null)).thenReturn(0);

        service.recoverInterruptedRuns();

        assertEquals(IndexStatus.FAILED, repo.getIndexStatus());
        assertEquals(IndexingService.INTERRUPTED_MESSAGE, repo.getErrorMessage());
    }

    @Test
    void startIndexingRefusesWhenAnotherRequestAlreadyClaimedTheRepo() {
        repo.setIndexStatus(IndexStatus.READY);
        when(repositoryRepository.findByIdAndUserId(repoId, userId)).thenReturn(Optional.of(repo));
        when(repositoryRepository.claimForIndexing(eq(repoId), eq(userId), eq(IndexStatus.INDEXING), any()))
                .thenReturn(0);

        assertThrows(BadRequestException.class, () -> service.startIndexing(repoId, userId));
    }

    @Test
    void startIndexingOfFailedRepoLocksChatUntilTheRunFinishes() {
        repo.setIndexStatus(IndexStatus.FAILED);
        when(repositoryRepository.findByIdAndUserId(repoId, userId)).thenReturn(Optional.of(repo));
        when(repositoryRepository.claimForIndexing(eq(repoId), eq(userId), eq(IndexStatus.INDEXING), any()))
                .thenReturn(1);
        when(repositoryRepository.save(repo)).thenReturn(repo);

        Repository result = service.startIndexing(repoId, userId);

        assertNull(result.getIndexedAt());
    }

    @Test
    void firstSyncWithoutFileListIsAFullReindexThatFillsIt() {
        when(indexedFileRepository.findByRepositoryId(repoId)).thenReturn(List.of());
        givenUserToken();
        givenHeadCommit();
        givenTreeWithTwoFiles();
        when(githubApiClient.getBlobBytes(eq("token"), eq("octo"), eq("demo"), anyString())).thenReturn(bytes("code\n"));

        service.syncAsync(repoId, userId);

        assertNotEquals(OLD_RUN, repo.getActiveIndexRunId());
        assertEquals(HEAD, repo.getLastIndexedCommitSha());
        assertEquals(2, savedRows().size());
        verify(vectorChunkStore).deleteAllExcept(repoId, repo.getActiveIndexRunId());
        verify(vectorChunkStore, never()).moveRun(any(), any(), any());
    }

    @Test
    void syncAtTheSameCommitReturnsWithoutReadingTheTree() {
        givenTrackedIndex(Map.of("src/App.java", "a1"));
        givenUserToken();
        when(githubApiClient.getHeadCommitSha("token", "octo", "demo", "main")).thenReturn("sha-1");
        when(indexedFileRepository.countByRepositoryId(repoId)).thenReturn(1L);

        service.syncAsync(repoId, userId);

        assertEquals(IndexStatus.READY, repo.getIndexStatus());
        assertEquals(OLD_RUN, repo.getActiveIndexRunId());
        assertEquals(1, repo.getFilesTotal());
        verify(githubApiClient, never()).getRepoTree(any(), any(), any(), any());
        verify(vectorStore, never()).add(any());
    }

    @Test
    void syncEmbedsOnlyAddedAndChangedFilesAndSwapsChunksAfterStoringThem() {
        givenTrackedIndex(Map.of("src/App.java", "a1", "README.md", "r1", "src/Old.java", "o1"));
        givenUserToken();
        givenHeadCommit();
        givenTree(Map.of("src/App.java", "a2", "README.md", "r1", "src/New.java", "n1"));
        when(githubApiClient.getBlobBytes(eq("token"), eq("octo"), eq("demo"), anyString())).thenReturn(bytes("code\n"));
        when(vectorChunkStore.countRun(repoId, OLD_RUN)).thenReturn(41);

        service.syncAsync(repoId, userId);

        // Only the changed and the new file are read; the unchanged README is skipped.
        verify(githubApiClient).getBlobBytes("token", "octo", "demo", "a2");
        verify(githubApiClient).getBlobBytes("token", "octo", "demo", "n1");
        verify(githubApiClient, never()).getBlobBytes("token", "octo", "demo", "r1");

        // New chunks are stored first (under the sync run), then old chunks go and the new ones become live.
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Document>> added = ArgumentCaptor.forClass(List.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> replaced = ArgumentCaptor.forClass(Collection.class);
        ArgumentCaptor<String> syncRun = ArgumentCaptor.forClass(String.class);
        InOrder order = inOrder(vectorStore, vectorChunkStore);
        order.verify(vectorStore).add(added.capture());
        order.verify(vectorChunkStore).deleteFilesInRun(eq(repoId), eq(OLD_RUN), replaced.capture());
        order.verify(vectorChunkStore).moveRun(eq(repoId), syncRun.capture(), eq(OLD_RUN));

        assertEquals(2, added.getValue().size());
        added.getValue().forEach(doc -> assertEquals(syncRun.getValue(), doc.getMetadata().get(RagSettings.METADATA_RUN_ID)));
        assertEquals(List.of("src/App.java", "src/New.java", "src/Old.java"), List.copyOf(replaced.getValue()));

        assertEquals(OLD_RUN, repo.getActiveIndexRunId());
        assertEquals(HEAD, repo.getLastIndexedCommitSha());
        assertEquals(IndexStatus.READY, repo.getIndexStatus());
        assertEquals(41, repo.getChunkCount());
        assertEquals(3, repo.getFilesTotal());
        verify(indexedFileRepository).deleteAll(argThat(
                (List<IndexedFile> gone) -> gone.size() == 1 && gone.get(0).getPath().equals("src/Old.java")));
        verify(vectorChunkStore, never()).deleteAllExcept(any(), any());
    }

    @Test
    void failedSyncDeletesOnlyItsOwnChunksAndKeepsTheOldIndex() {
        givenTrackedIndex(Map.of("src/App.java", "a1"));
        givenUserToken();
        givenHeadCommit();
        givenTree(Map.of("src/App.java", "a2"));
        when(githubApiClient.getBlobBytes(eq("token"), eq("octo"), eq("demo"), anyString())).thenReturn(bytes("code\n"));
        doThrow(new ResourceAccessException("Connection refused")).when(vectorStore).add(any());
        when(vectorChunkStore.countRun(repoId, OLD_RUN)).thenReturn(40);

        service.syncAsync(repoId, userId);

        assertEquals(IndexStatus.READY, repo.getIndexStatus());
        assertEquals(OLD_RUN, repo.getActiveIndexRunId());
        assertEquals("sha-1", repo.getLastIndexedCommitSha());
        assertEquals("Connection refused", repo.getErrorMessage());
        verify(vectorChunkStore).deleteRun(eq(repoId), argThat(run -> !OLD_RUN.equals(run)));
        verify(vectorChunkStore, never()).deleteFilesInRun(any(), any(), any());
        verify(vectorChunkStore, never()).moveRun(any(), any(), any());
        verify(indexedFileRepository, never()).saveAll(any());
    }

    @Test
    void binaryFileIsSkippedAndReportedWhileTheRestIsIndexed() {
        givenUserToken();
        givenHeadCommit();
        givenTreeWithTwoFiles();
        when(githubApiClient.getBlobBytes("token", "octo", "demo", "a1")).thenReturn(bytes("class App {}\n"));
        when(githubApiClient.getBlobBytes("token", "octo", "demo", "r1")).thenReturn(new byte[] { 'G', 'I', 'F', 0, 1 });

        service.indexAsync(repoId, userId);

        assertEquals(IndexStatus.READY, repo.getIndexStatus());
        assertEquals(1, repo.getChunkCount());
        assertEquals(1, repo.getFilesSkipped());
        assertTrue(repo.getSkippedFiles().startsWith("README.md: looks binary"));
        assertEquals(List.of("src/App.java"), savedRows().stream().map(IndexedFile::getPath).toList());
    }

    @Test
    void fileWithAChunkTheStoreRejectsIsDroppedCompletelyAndReported() {
        givenUserToken();
        givenHeadCommit();
        givenTreeWithTwoFiles();
        when(githubApiClient.getBlobBytes(eq("token"), eq("octo"), eq("demo"), anyString())).thenReturn(bytes("code\n"));
        doAnswer(invocation -> {
            List<Document> docs = invocation.getArgument(0);
            if (docs.stream().anyMatch(doc -> "README.md".equals(doc.getMetadata().get("filePath")))) {
                throw new DataIntegrityViolationException("insert failed",
                        new SQLException("NaN not allowed in vector", "22000"));
            }
            return null;
        }).when(vectorStore).add(any());

        service.indexAsync(repoId, userId);

        String newRun = repo.getActiveIndexRunId();
        assertNotEquals(OLD_RUN, newRun);
        assertEquals(IndexStatus.READY, repo.getIndexStatus());
        assertEquals(1, repo.getChunkCount());
        assertEquals(1, repo.getFilesSkipped());
        assertTrue(repo.getSkippedFiles().contains("NaN not allowed in vector"));
        // Any chunks of the rejected file stored in this run are removed, so it is not half indexed.
        verify(vectorChunkStore).deleteFilesInRun(repoId, newRun, List.of("README.md"));
        assertEquals(List.of("src/App.java"), savedRows().stream().map(IndexedFile::getPath).toList());
    }
}

