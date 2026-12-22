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

import com.parasparte12.javaproject.entity.RepoOverview;

public interface RepoOverviewRepository extends JpaRepository<RepoOverview, UUID> {

    Optional<RepoOverview> findByRepositoryId(UUID repositoryId);

    List<RepoOverview> findByRunningTrue();

    /**
     * Marks the overview as being generated in one SQL statement, but only if no job runs yet.
     *
     * @return 1 if this call started the job, 0 if one is already running
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("""
            update RepoOverview o
               set o.running = true,
                   o.lastError = null,
                   o.updatedAt = :now
             where o.repositoryId = :repositoryId
               and o.running = false
            """)
    int claim(@Param("repositoryId") UUID repositoryId, @Param("now") Instant now);
}
