package com.parasparte12.javaproject.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.parasparte12.javaproject.entity.IndexedFile;

public interface IndexedFileRepository extends JpaRepository<IndexedFile, UUID> {

    List<IndexedFile> findByRepositoryId(UUID repositoryId);

    long countByRepositoryId(UUID repositoryId);

    /** Removes the whole file list of a repository in one statement (used before a full re-index writes a new one). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from IndexedFile f where f.repositoryId = :repositoryId")
    int deleteAllForRepository(@Param("repositoryId") UUID repositoryId);
}
