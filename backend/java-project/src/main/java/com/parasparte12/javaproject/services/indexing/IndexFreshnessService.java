package com.parasparte12.javaproject.services.indexing;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.parasparte12.javaproject.dto.FreshnessResponse;
import com.parasparte12.javaproject.dto.FreshnessResponse.Status;
import com.parasparte12.javaproject.entity.IndexStatus;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.exceptions.NotFoundException;
import com.parasparte12.javaproject.repository.IndexedFileRepository;
import com.parasparte12.javaproject.repository.RepositoryRepository;
import com.parasparte12.javaproject.services.UserService;
import com.parasparte12.javaproject.services.github.GitHubRateLimiter;
import com.parasparte12.javaproject.services.github.GithubApiClient;

import lombok.extern.slf4j.Slf4j;

/**
 * Tells whether a repository's index is behind its default branch.
 *
 * <p>Cost: one small call for the latest commit SHA, plus one tree call only when there are new commits
 * (to count the changed files). Answers are cached per repository for {@code app.indexing.freshness-cache-seconds},
 * and the cache entry is ignored as soon as the index moves to another commit.
 */
@Service
@Slf4j
public class IndexFreshnessService {

    private record CachedCheck(String indexedSha, Instant expiresAt, FreshnessResponse response) {
    }

    private final RepositoryRepository repositoryRepository;
    private final IndexedFileRepository indexedFileRepository;
    private final UserService userService;
    private final GithubApiClient githubApiClient;
    private final GitHubRateLimiter rateLimiter;
    private final CodeFileFilter fileFilter;
    private final long maxFileBytes;
    private final Duration cacheTtl;
    private final Map<UUID, CachedCheck> cache = new ConcurrentHashMap<>();

    public IndexFreshnessService(RepositoryRepository repositoryRepository,
                                 IndexedFileRepository indexedFileRepository,
                                 UserService userService,
                                 GithubApiClient githubApiClient,
                                 GitHubRateLimiter rateLimiter,
                                 CodeFileFilter fileFilter,
                                 @Value("${app.indexing.max-file-bytes:102400}") long maxFileBytes,
                                 @Value("${app.indexing.freshness-cache-seconds:120}") long cacheSeconds) {
        this.repositoryRepository = repositoryRepository;
        this.indexedFileRepository = indexedFileRepository;
        this.userService = userService;
        this.githubApiClient = githubApiClient;
        this.rateLimiter = rateLimiter;
        this.fileFilter = fileFilter;
        this.maxFileBytes = maxFileBytes;
        this.cacheTtl = Duration.ofSeconds(Math.max(0, cacheSeconds));
    }

    public FreshnessResponse check(UUID repoId, UUID userId) {
        Repository repo = repositoryRepository.findByIdAndUserId(repoId, userId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));

        // These answers come from our own database, so GitHub is not asked.
        if (repo.getIndexStatus() == IndexStatus.INDEXING) {
            return local(repo, Status.INDEXING, "Indexing is running");
        }
        if (repo.getIndexStatus() != IndexStatus.READY) {
            return local(repo, Status.NOT_INDEXED, "Repository is not indexed yet");
        }
        String indexedSha = repo.getLastIndexedCommitSha();
        if (indexedSha == null || indexedFileRepository.countByRepositoryId(repoId) == 0) {
            return local(repo, Status.UNTRACKED,
                    "Indexed before change tracking. The first update rebuilds the whole index.");
        }

        Instant now = Instant.now();
        CachedCheck cached = cache.get(repoId);
        if (cached != null && cached.indexedSha().equals(indexedSha) && now.isBefore(cached.expiresAt())) {
            return cached.response();
        }

        FreshnessResponse response = askGitHub(repo, userId, now);
        cache.put(repoId, new CachedCheck(indexedSha, now.plus(cacheTtl), response));
        return response;
    }

    private FreshnessResponse askGitHub(Repository repo, UUID userId, Instant now) {
        String indexedSha = repo.getLastIndexedCommitSha();
        try {
            String token = userService.decryptAccessToken(userService.requiredUser(userId));
            rateLimiter.pause();
            String headSha = githubApiClient.getHeadCommitSha(
                    token, repo.getOwner(), repo.getName(), repo.getDefaultBranch());
            if (headSha.equals(indexedSha)) {
                return new FreshnessResponse(repo.getId(), Status.UP_TO_DATE, indexedSha, headSha, 0, now, null);
            }

            rateLimiter.pause();
            RepoTreeFiles tree = RepoTreeFiles.from(
                    githubApiClient.getRepoTree(token, repo.getOwner(), repo.getName(), headSha),
                    fileFilter, maxFileBytes);
            Map<String, String> indexed = new HashMap<>();
            indexedFileRepository.findByRepositoryId(repo.getId())
                    .forEach(row -> indexed.put(row.getPath(), row.getBlobSha()));
            int changed = IndexDiff.between(tree.blobShas(), indexed).changedFileCount();

            String message = changed == 0 ? "New commits, but no indexed file changed" : null;
            return new FreshnessResponse(repo.getId(), Status.BEHIND, indexedSha, headSha, changed, now, message);
        } catch (Exception ex) {
            log.warn("Could not check freshness of {}: {}", repo.getFullName(), ex.getMessage());
            return new FreshnessResponse(repo.getId(), Status.UNKNOWN, indexedSha, null, null, now,
                    "Could not check GitHub right now");
        }
    }

    private static FreshnessResponse local(Repository repo, Status status, String message) {
        return new FreshnessResponse(repo.getId(), status, repo.getLastIndexedCommitSha(), null, null,
                Instant.now(), message);
    }
}
