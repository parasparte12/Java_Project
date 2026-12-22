package com.parasparte12.javaproject.services.indexing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.parasparte12.javaproject.dto.FreshnessResponse;
import com.parasparte12.javaproject.dto.FreshnessResponse.Status;
import com.parasparte12.javaproject.entity.IndexStatus;
import com.parasparte12.javaproject.entity.IndexedFile;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.entity.User;
import com.parasparte12.javaproject.repository.IndexedFileRepository;
import com.parasparte12.javaproject.repository.RepositoryRepository;
import com.parasparte12.javaproject.services.UserService;
import com.parasparte12.javaproject.services.github.GitHubRateLimiter;
import com.parasparte12.javaproject.services.github.GithubApiClient;

/** Freshness checks with mocked GitHub and database: no Postgres or network needed. */
@ExtendWith(MockitoExtension.class)
class IndexFreshnessServiceTest {

    @Mock private RepositoryRepository repositoryRepository;
    @Mock private IndexedFileRepository indexedFileRepository;
    @Mock private UserService userService;
    @Mock private GithubApiClient githubApiClient;
    @Mock private GitHubRateLimiter rateLimiter;

    private final UUID repoId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private IndexFreshnessService service;
    private Repository repo;

    @BeforeEach
    void setUp() {
        service = new IndexFreshnessService(repositoryRepository, indexedFileRepository, userService,
                githubApiClient, rateLimiter, new CodeFileFilter(), 102_400, 120);
        repo = Repository.builder()
                .id(repoId).userId(userId)
                .owner("octo").name("demo").fullName("octo/demo").defaultBranch("main")
                .indexStatus(IndexStatus.READY)
                .indexedAt(Instant.parse("2026-01-01T00:00:00Z"))
                .activeIndexRunId("run-1")
                .lastIndexedCommitSha("sha-1")
                .build();
        when(repositoryRepository.findByIdAndUserId(repoId, userId)).thenReturn(Optional.of(repo));
        lenient().when(indexedFileRepository.countByRepositoryId(repoId)).thenReturn(2L);
        User user = new User();
        lenient().when(userService.requiredUser(userId)).thenReturn(user);
        lenient().when(userService.decryptAccessToken(user)).thenReturn("token");
    }

    @Test
    void upToDateAnswerIsCachedSoGitHubIsAskedOnce() {
        when(githubApiClient.getHeadCommitSha("token", "octo", "demo", "main")).thenReturn("sha-1");

        FreshnessResponse first = service.check(repoId, userId);
        FreshnessResponse second = service.check(repoId, userId);

        assertEquals(Status.UP_TO_DATE, first.status());
        assertEquals(first, second);
        verify(githubApiClient, times(1)).getHeadCommitSha(any(), any(), any(), any());
        verify(githubApiClient, never()).getRepoTree(any(), any(), any(), any());
    }

    @Test
    void behindCountsChangedFilesWithOneTreeCall() {
        when(githubApiClient.getHeadCommitSha("token", "octo", "demo", "main")).thenReturn("sha-2");
        when(githubApiClient.getRepoTree("token", "octo", "demo", "sha-2")).thenReturn(Map.of("tree", List.of(
                Map.of("type", "blob", "path", "src/App.java", "size", 100, "sha", "a2"),
                Map.of("type", "blob", "path", "README.md", "size", 100, "sha", "r1"))));
        when(indexedFileRepository.findByRepositoryId(repoId)).thenReturn(List.of(
                row("src/App.java", "a1"), row("README.md", "r1"), row("src/Old.java", "o1")));

        FreshnessResponse response = service.check(repoId, userId);

        assertEquals(Status.BEHIND, response.status());
        assertEquals(2, response.changedFiles()); // App.java changed, Old.java removed
        assertEquals("sha-2", response.headCommitSha());
        verify(githubApiClient, never()).getBlobContent(any(), any(), any(), any());
    }

    @Test
    void cacheIsIgnoredOnceTheIndexMovedToANewCommit() {
        when(githubApiClient.getHeadCommitSha("token", "octo", "demo", "main")).thenReturn("sha-1", "sha-2");

        service.check(repoId, userId);
        repo.setLastIndexedCommitSha("sha-2"); // a sync finished in the meantime
        FreshnessResponse after = service.check(repoId, userId);

        assertEquals(Status.UP_TO_DATE, after.status());
        verify(githubApiClient, times(2)).getHeadCommitSha(any(), any(), any(), any());
    }

    @Test
    void repoIndexedBeforeChangeTrackingIsUntrackedWithoutAskingGitHub() {
        repo.setLastIndexedCommitSha(null);

        FreshnessResponse response = service.check(repoId, userId);

        assertEquals(Status.UNTRACKED, response.status());
        verify(githubApiClient, never()).getHeadCommitSha(any(), any(), any(), any());
    }

    @Test
    void runningIndexAndMissingIndexDoNotAskGitHub() {
        repo.setIndexStatus(IndexStatus.INDEXING);
        assertEquals(Status.INDEXING, service.check(repoId, userId).status());

        repo.setIndexStatus(IndexStatus.PENDING);
        assertEquals(Status.NOT_INDEXED, service.check(repoId, userId).status());

        verify(githubApiClient, never()).getHeadCommitSha(any(), any(), any(), any());
    }

    @Test
    void gitHubErrorGivesUnknownInsteadOfAnError() {
        when(githubApiClient.getHeadCommitSha("token", "octo", "demo", "main"))
                .thenThrow(new IllegalStateException("403 rate limit exceeded"));

        FreshnessResponse response = service.check(repoId, userId);

        assertEquals(Status.UNKNOWN, response.status());
        assertNull(response.changedFiles());
    }

    private IndexedFile row(String path, String sha) {
        return IndexedFile.builder().repositoryId(repoId).path(path).blobSha(sha).chunkCount(1).build();
    }
}
