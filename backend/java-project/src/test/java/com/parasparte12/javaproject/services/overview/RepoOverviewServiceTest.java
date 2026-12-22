package com.parasparte12.javaproject.services.overview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.parasparte12.javaproject.dto.OverviewResponse;
import com.parasparte12.javaproject.entity.IndexStatus;
import com.parasparte12.javaproject.entity.RepoOverview;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.entity.User;
import com.parasparte12.javaproject.exceptions.BadRequestException;
import com.parasparte12.javaproject.repository.RepoOverviewRepository;
import com.parasparte12.javaproject.repository.RepositoryRepository;
import com.parasparte12.javaproject.services.UserService;
import com.parasparte12.javaproject.services.github.GithubApiClient;

import tools.jackson.databind.json.JsonMapper;

/** GitHub, the model and the database are mocks: no network, Ollama or Postgres needed. */
class RepoOverviewServiceTest {

    private final RepoOverviewRepository overviews = mock(RepoOverviewRepository.class);
    private final RepositoryRepository repositories = mock(RepositoryRepository.class);
    private final UserService userService = mock(UserService.class);
    private final GithubApiClient github = mock(GithubApiClient.class);
    private final OverviewWriter writer = mock(OverviewWriter.class);
    private final RepoOverviewService service = new RepoOverviewService(
            overviews, repositories, userService, github, writer, JsonMapper.builder().build());

    private final UUID repoId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private Repository repo;
    private RepoOverview row;

    @BeforeEach
    void setUp() {
        repo = Repository.builder().id(repoId).userId(userId).owner("octo").name("demo").fullName("octo/demo")
                .defaultBranch("main").indexStatus(IndexStatus.READY).indexedAt(Instant.now())
                .lastIndexedCommitSha("sha-1").build();
        row = RepoOverview.builder().id(UUID.randomUUID()).repositoryId(repoId).build();
        when(repositories.findByIdAndUserId(repoId, userId)).thenReturn(Optional.of(repo));
        when(repositories.findById(repoId)).thenReturn(Optional.of(repo));
        when(overviews.findByRepositoryId(repoId)).thenReturn(Optional.of(row));
        User user = new User();
        lenient().when(userService.requiredUser(userId)).thenReturn(user);
        lenient().when(userService.decryptAccessToken(user)).thenReturn("token");
    }

    private void givenRepositoryOnGitHub(String modelAnswer) {
        when(github.getRepoTree("token", "octo", "demo", "sha-1")).thenReturn(Map.of("tree", List.of(
                Map.of("type", "blob", "path", "README.md", "sha", "r1"),
                Map.of("type", "blob", "path", "backend/pom.xml", "sha", "p1"),
                Map.of("type", "blob", "path", "frontend/package.json", "sha", "f1"))));
        when(github.getBlobBytes("token", "octo", "demo", "r1"))
                .thenReturn("# Demo\nChat with your code.".getBytes(StandardCharsets.UTF_8));
        when(writer.write(anyString())).thenReturn(modelAnswer);
    }

    @Test
    void secondClickWhileRunningIsRefused() {
        when(overviews.claim(any(), any())).thenReturn(0);

        assertThrows(BadRequestException.class, () -> service.start(repoId, userId));
    }

    @Test
    void repositoryWithoutIndexCannotGetAnOverview() {
        repo.setIndexStatus(IndexStatus.PENDING);
        repo.setIndexedAt(null);

        assertThrows(BadRequestException.class, () -> service.start(repoId, userId));
        verify(overviews, never()).claim(any(), any());
    }

    @Test
    void generatedOverviewStoresFactsSummaryValidDiagramAndCommit() {
        row.setRunning(true);
        givenRepositoryOnGitHub("SUMMARY: A demo.\n```mermaid\nflowchart LR\nUI[frontend] --> API[backend]\n```");

        service.generateAsync(repoId, userId);

        assertFalse(row.isRunning());
        assertEquals("sha-1", row.getCommitSha());
        assertEquals("A demo.", row.getSummary());
        assertEquals("flowchart LR\nUI[frontend] --> API[backend]", row.getMermaid());
        assertNull(row.getDiagramProblem());
        assertTrue(row.getFactsJson().contains("backend/pom.xml"));

        OverviewResponse response = service.get(repoId, userId);
        assertEquals("READY", response.status());
        assertEquals(2, response.facts().modules().size());
        assertFalse(response.outOfDate());
    }

    @Test
    void invalidDiagramIsDroppedAndTheReasonKept() {
        row.setRunning(true);
        givenRepositoryOnGitHub("SUMMARY: A demo.\n```mermaid\nflowchart LR\nA[<script>] --> B\n```");

        service.generateAsync(repoId, userId);

        assertNull(row.getMermaid());
        assertEquals("the diagram contains characters that are not allowed", row.getDiagramProblem());
        assertEquals("A demo.", row.getSummary());
    }

    @Test
    void failedRunKeepsThePreviousOverview() {
        row.setRunning(true);
        row.setSummary("Old summary");
        row.setGeneratedAt(Instant.parse("2026-01-01T00:00:00Z"));
        when(github.getRepoTree(any(), any(), any(), any())).thenThrow(new IllegalStateException("GitHub is down"));

        service.generateAsync(repoId, userId);

        assertFalse(row.isRunning());
        assertEquals("Old summary", row.getSummary());
        assertEquals("GitHub is down", row.getLastError());
        verify(writer, never()).write(any());
    }

    @Test
    void restartEndsInterruptedRuns() {
        row.setRunning(true);
        when(overviews.findByRunningTrue()).thenReturn(List.of(row));

        service.recoverInterruptedRuns();

        assertFalse(row.isRunning());
        assertEquals(RepoOverviewService.INTERRUPTED_MESSAGE, row.getLastError());
    }

    @Test
    void overviewIsOutOfDateWhenTheIndexMovedOn() {
        row.setGeneratedAt(Instant.now());
        row.setCommitSha("sha-0");

        OverviewResponse response = service.get(repoId, userId);

        assertTrue(response.outOfDate());
        assertEquals("sha-1", response.indexedCommitSha());
    }

    @Test
    void neverGeneratedOverviewHasStatusNone() {
        when(overviews.findByRepositoryId(repoId)).thenReturn(Optional.empty());

        OverviewResponse response = service.get(repoId, userId);

        assertEquals("NONE", response.status());
        assertNull(response.facts());
    }
}
