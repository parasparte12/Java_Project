package com.parasparte12.javaproject.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.parasparte12.javaproject.entity.IndexStatus;
import com.parasparte12.javaproject.entity.Repository;

public interface RepositoryRepository extends JpaRepository<Repository, UUID> {

    List<Repository> findByUserIdOrderByFullNameAsc(UUID userId);

    Optional<Repository> findByIdAndUserId(UUID id, UUID userId);

    Optional<Repository> findByUserIdAndGithubRepoId(UUID userId, Long githubRepoId);

    List<Repository> findByIndexStatus(IndexStatus indexStatus);

    /**
     * Flips the repository to INDEXING in one SQL statement, but only if it is not INDEXING already.
     * Postgres locks the row, so when two clicks arrive at the same time only one of them gets 1 back.
     *
     * @return 1 if this call claimed the repository, 0 if it is already being indexed (or not found)
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("""
            update Repository r
               set r.indexStatus = :indexing,
                   r.filesTotal = 0,
                   r.filesProcessed = 0,
                   r.errorMessage = null,
                   r.updatedAt = :now
             where r.id = :id
               and r.userId = :userId
               and r.indexStatus <> :indexing
            """)
    int claimForIndexing(@Param("id") UUID id,
                         @Param("userId") UUID userId,
                         @Param("indexing") IndexStatus indexing,
                         @Param("now") Instant now);
}
