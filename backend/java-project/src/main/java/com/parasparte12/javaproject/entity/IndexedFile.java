package com.parasparte12.javaproject.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One file that is part of a repository's live index, with the Git blob SHA it was indexed from.
 * Comparing these SHAs with a fresh GitHub tree shows which files were added, changed or removed.
 */
@Entity
@Table(name = "indexed_files", uniqueConstraints = @UniqueConstraint(columnNames = { "repository_id", "path" }))
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class IndexedFile {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "repository_id", nullable = false)
    private UUID repositoryId;

    @Column(nullable = false, length = 1000)
    private String path;

    @Column(name = "blob_sha", nullable = false, length = 64)
    private String blobSha;

    @Column(name = "chunk_count", nullable = false)
    private int chunkCount;
}
