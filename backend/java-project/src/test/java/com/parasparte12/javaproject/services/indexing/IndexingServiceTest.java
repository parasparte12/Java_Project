package com.parasparte12.javaproject.services.indexing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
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
import org.springframework.test.util.ReflectionTestUtils;

import com.parasparte12.javaproject.entity.IndexStatus;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.entity.User;
import com.parasparte12.javaproject.exceptions.BadRequestException;
import com.parasparte12.javaproject.repository.RepositoryRepository;
import com.parasparte12.javaproject.services.UserService;
import com.parasparte12.javaproject.services.ai.RagSettings;
import com.parasparte12.javaproject.services.github.GitHubRateLimiter;
import com.parasparte12.javaproject.services.github.GithubApiClient;

/** Unit tests with fakes (mocks) for GitHub, the vector store and the database: no Postgres or Ollama needed. */
@ExtendWith(MockitoExtension.class)
class IndexingServiceTest {

    private static final String OLD_RUN = "old-run";

    @Mock private RepositoryRepository repositoryRepository;
    @Mock private UserService userService;
    @Mock private GithubApiClient githubApiClient;
    @Mock private GitHubRateLimiter rateLimiter;
    @Mock private VectorStore vectorStore;
    @Mock private VectorChunkStore vectorChunkStore;

    private final UUID repoId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private IndexingService service;
    private Repository repo;

    @BeforeEach
    void setUp() {
        CodeFileFilter fileFilter = new CodeFileFilter();
        CodeChunker chunker = new CodeChunker(800, 100, fileFilter);
        service = new IndexingService(repositoryRepository, userService, githubApiClient, fileFilter,
                chunker, rateLimiter, vectorStore, vectorChunkStore);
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

    private void givenUserToken() {
        User user = new User();
        when(userService.requiredUser(userId)).thenReturn(user);
        when(userService.decryptAccessToken(user)).thenReturn("token");
    }

    private void givenTreeWithTwoFiles() {
        Map<String, Object> tree = Map.of("tree", List.of(
                Map.of("type", "blob", "path", "src/App.java", "size", 100),
                Map.of("type", "blob", "path", "README.md", "size", 50)));
        when(githubApiClient.getRepoTree("token", "octo", "demo", "main")).thenReturn(tree);
    }

    @Test
    void successfulRunActivatesNewRunAndOnlyThenDeletesOldChunks() {
        givenUserToken();
        givenTreeWithTwoFiles();
        when(githubApiClient.getFileContent(eq("token"), eq("octo"), eq("demo"), anyString()))
                .thenReturn("line one\nline two\n");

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
    }

    @Test
    void failedTreeFetchKeepsPreviousIndexAndReturnsToReady() {
        givenUserToken();
        when(githubApiClient.getRepoTree("token", "octo", "demo", "main"))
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
    }

    @Test
    void runWhereEveryFileFailsDoesNotReplaceTheOldIndex() {
        givenUserToken();
        givenTreeWithTwoFiles();
        when(githubApiClient.getFileContent(eq("token"), eq("octo"), eq("demo"), anyString()))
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
        when(githubApiClient.getRepoTree("token", "octo", "demo", "main"))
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
}
