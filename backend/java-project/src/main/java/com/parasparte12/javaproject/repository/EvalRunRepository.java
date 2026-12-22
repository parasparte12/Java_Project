package com.parasparte12.javaproject.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.parasparte12.javaproject.entity.EvalRun;

public interface EvalRunRepository extends JpaRepository<EvalRun, UUID> {

    List<EvalRun> findTop10ByRepositoryIdOrderByCreatedAtDesc(UUID repositoryId);
}
