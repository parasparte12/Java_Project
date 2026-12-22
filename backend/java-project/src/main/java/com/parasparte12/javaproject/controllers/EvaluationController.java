package com.parasparte12.javaproject.controllers;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.parasparte12.javaproject.dto.EvalQuestionRequest;
import com.parasparte12.javaproject.dto.EvalQuestionResponse;
import com.parasparte12.javaproject.dto.EvalRunRequest;
import com.parasparte12.javaproject.dto.EvalRunResponse;
import com.parasparte12.javaproject.dto.EvalSeedResponse;
import com.parasparte12.javaproject.security.CurrentUser;
import com.parasparte12.javaproject.services.evaluation.EvaluationService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Evaluation questions and runs for one repository. */
@RestController
@RequestMapping("/api/repos/{repoId}/eval")
@RequiredArgsConstructor
public class EvaluationController {

    private final CurrentUser currentUser;
    private final EvaluationService evaluationService;

    @GetMapping("/questions")
    public List<EvalQuestionResponse> listQuestions(@PathVariable UUID repoId) {
        return evaluationService.listQuestions(currentUser.require().getId(), repoId);
    }

    @PostMapping("/questions")
    public EvalQuestionResponse addQuestion(@PathVariable UUID repoId,
                                            @Valid @RequestBody EvalQuestionRequest request) {
        return evaluationService.addQuestion(currentUser.require().getId(), repoId, request);
    }

    @DeleteMapping("/questions/{questionId}")
    public ResponseEntity<Void> deleteQuestion(@PathVariable UUID repoId, @PathVariable UUID questionId) {
        evaluationService.deleteQuestion(currentUser.require().getId(), repoId, questionId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/questions/seed")
    public EvalSeedResponse seedQuestions(@PathVariable UUID repoId) {
        return evaluationService.seedDefaults(currentUser.require().getId(), repoId);
    }

    @GetMapping("/runs")
    public List<EvalRunResponse> listRuns(@PathVariable UUID repoId) {
        return evaluationService.listRuns(currentUser.require().getId(), repoId);
    }

    @PostMapping("/runs")
    public EvalRunResponse run(@PathVariable UUID repoId,
                               @Valid @RequestBody(required = false) EvalRunRequest request) {
        String label = request == null ? null : request.label();
        Boolean hybrid = request == null ? null : request.hybrid();
        return evaluationService.runEvaluation(currentUser.require().getId(), repoId, label, hybrid);
    }
}
