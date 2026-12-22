package com.parasparte12.javaproject.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.parasparte12.javaproject.entity.EvalQuestion;

public interface EvalQuestionRepository extends JpaRepository<EvalQuestion, UUID> {

    List<EvalQuestion> findByRepositoryIdOrderByCreatedAtAsc(UUID repositoryId);

    Optional<EvalQuestion> findByIdAndRepositoryId(UUID id, UUID repositoryId);

    long countByRepositoryId(UUID repositoryId);
}
