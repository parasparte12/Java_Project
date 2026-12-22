package com.parasparte12.javaproject.services.evaluation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.parasparte12.javaproject.dto.EvalQuestionRequest;
import com.parasparte12.javaproject.dto.EvalQuestionResponse;
import com.parasparte12.javaproject.dto.EvalQuestionResult;
import com.parasparte12.javaproject.dto.EvalRunResponse;
import com.parasparte12.javaproject.dto.EvalSeedResponse;
import com.parasparte12.javaproject.entity.EvalQuestion;
import com.parasparte12.javaproject.entity.EvalRun;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.exceptions.BadRequestException;
import com.parasparte12.javaproject.exceptions.NotFoundException;
import com.parasparte12.javaproject.repository.EvalQuestionRepository;
import com.parasparte12.javaproject.repository.EvalRunRepository;
import com.parasparte12.javaproject.services.RepoService;
import com.parasparte12.javaproject.services.ai.CodeContextRetriever;
import com.parasparte12.javaproject.services.evaluation.RetrievalMetrics.QuestionScore;
import com.parasparte12.javaproject.services.evaluation.RetrievalMetrics.RetrievedChunk;
import com.parasparte12.javaproject.services.indexing.VectorChunkStore;

import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Evaluation harness: stores test questions per repository and measures how well retrieval finds
 * the expected files. Only retrieval runs (no chat model), so a run is fast and costs no LLM time.
 */
@Service
@RequiredArgsConstructor
public class EvaluationService {

    static final int MAX_QUESTIONS = 50;
    private static final int TOP_PATHS_SHOWN = 5;
    private static final String DEFAULT_LABEL = "run";

    private final RepoService repoService;
    private final EvalQuestionRepository questionRepository;
    private final EvalRunRepository runRepository;
    private final CodeContextRetriever retriever;
    private final VectorChunkStore vectorChunkStore;
    private final JsonMapper jsonMapper;

    @Transactional(readOnly = true)
    public List<EvalQuestionResponse> listQuestions(UUID userId, UUID repoId) {
        repoService.requireOwned(repoId, userId);
        return questionRepository.findByRepositoryIdOrderByCreatedAtAsc(repoId).stream()
                .map(this::toQuestionResponse)
                .toList();
    }

    @Transactional
    public EvalQuestionResponse addQuestion(UUID userId, UUID repoId, EvalQuestionRequest request) {
        repoService.requireOwned(repoId, userId);
        List<String> expectedPaths = clean(request.expectedPaths());
        if (expectedPaths.isEmpty()) {
            throw new BadRequestException("Add at least one expected file path");
        }
        requireRoomForQuestions(repoId);

        EvalQuestion saved = questionRepository.save(EvalQuestion.builder()
                .repositoryId(repoId)
                .question(request.question().trim())
                .expectedPaths(String.join("\n", expectedPaths))
                .keywords(String.join("\n", clean(request.keywords())))
                .build());
        return toQuestionResponse(saved);
    }

    @Transactional
    public void deleteQuestion(UUID userId, UUID repoId, UUID questionId) {
        repoService.requireOwned(repoId, userId);
        EvalQuestion question = questionRepository.findByIdAndRepositoryId(questionId, repoId)
                .orElseThrow(() -> new NotFoundException("Evaluation question not found"));
        questionRepository.delete(question);
    }

    /** Adds the default questions whose expected files exist in the index; skips duplicates. */
    @Transactional
    public EvalSeedResponse seedDefaults(UUID userId, UUID repoId) {
        Repository repo = requireSearchable(userId, repoId);
        List<String> indexedPaths = vectorChunkStore.listFilePaths(repoId, repo.getActiveIndexRunId());
        List<EvalSeedQuestions.Seed> seeds = EvalSeedQuestions.build(indexedPaths);

        Set<String> existing = questionRepository.findByRepositoryIdOrderByCreatedAtAsc(repoId).stream()
                .map(q -> q.getQuestion().trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        long room = MAX_QUESTIONS - existing.size();

        int added = 0;
        for (EvalSeedQuestions.Seed seed : seeds) {
            if (added >= room || existing.contains(seed.question().toLowerCase(Locale.ROOT))) {
                continue;
            }
            questionRepository.save(EvalQuestion.builder()
                    .repositoryId(repoId)
                    .question(seed.question())
                    .expectedPaths(String.join("\n", seed.expectedPaths()))
                    .keywords("")
                    .build());
            added++;
        }
        return new EvalSeedResponse(added, EvalSeedQuestions.questionCount() - added);
    }

    /**
     * Runs every question through retrieval and stores the scores. Deliberately not one transaction:
     * each question needs an embedding call, and a database connection should not wait for that.
     */
    public EvalRunResponse runEvaluation(UUID userId, UUID repoId, String label, Boolean hybrid) {
        Repository repo = requireSearchable(userId, repoId);
        List<EvalQuestion> questions = questionRepository.findByRepositoryIdOrderByCreatedAtAsc(repoId);
        if (questions.isEmpty()) {
            throw new BadRequestException("Add some evaluation questions first");
        }

        boolean useHybrid = hybrid != null ? hybrid : retriever.hybridEnabled();
        int k = retriever.topK();
        List<QuestionScore> scores = new ArrayList<>();
        List<EvalQuestionResult> results = new ArrayList<>();
        for (EvalQuestion question : questions) {
            List<Document> documents = retriever.search(repo, question.getQuestion(), useHybrid);
            List<RetrievedChunk> chunks = documents.stream().map(EvaluationService::toChunk).toList();
            List<String> expected = lines(question.getExpectedPaths());
            QuestionScore score = RetrievalMetrics.score(expected, lines(question.getKeywords()), chunks, k);
            scores.add(score);
            TopFiles top = topFiles(documents);
            results.add(new EvalQuestionResult(question.getQuestion(), expected, score.hit(), score.firstHitRank(),
                    score.chunksReturned(), score.keywordRecall(), top.paths(), top.similarities()));
        }

        RetrievalMetrics.Summary summary = RetrievalMetrics.summarize(scores);
        EvalRun run = runRepository.save(EvalRun.builder()
                .repositoryId(repoId)
                .label(label == null || label.isBlank() ? DEFAULT_LABEL : label.trim())
                .retrievalMode(useHybrid ? "hybrid" : "vector")
                .k(k)
                .questionCount(summary.questionCount())
                .hitAtK(summary.hitAtK())
                .mrr(summary.mrr())
                .avgChunks(summary.avgChunks())
                .keywordRecall(summary.keywordRecall())
                .details(jsonMapper.writeValueAsString(results))
                .build());
        return toRunResponse(run);
    }

    @Transactional(readOnly = true)
    public List<EvalRunResponse> listRuns(UUID userId, UUID repoId) {
        repoService.requireOwned(repoId, userId);
        return runRepository.findTop10ByRepositoryIdOrderByCreatedAtDesc(repoId).stream()
                .map(this::toRunResponse)
                .toList();
    }

    private Repository requireSearchable(UUID userId, UUID repoId) {
        Repository repo = repoService.requireOwned(repoId, userId);
        if (!repo.hasSearchableIndex()) {
            throw new BadRequestException("Index the repository before using the evaluation");
        }
        return repo;
    }

    private void requireRoomForQuestions(UUID repoId) {
        if (questionRepository.countByRepositoryId(repoId) >= MAX_QUESTIONS) {
            throw new BadRequestException("A repository can have at most " + MAX_QUESTIONS + " evaluation questions");
        }
    }

    private static RetrievedChunk toChunk(Document document) {
        Object path = document.getMetadata().get("filePath");
        return new RetrievedChunk(path == null ? "" : String.valueOf(path), document.getText());
    }

    /** The first few distinct files in result order, each with the best vector similarity of its chunks. */
    private record TopFiles(List<String> paths, List<Double> similarities) {
    }

    private static TopFiles topFiles(List<Document> documents) {
        Map<String, Double> best = new LinkedHashMap<>();
        for (Document document : documents) {
            String path = toChunk(document).filePath();
            if (!best.containsKey(path) && best.size() >= TOP_PATHS_SHOWN) {
                continue;
            }
            Double score = document.getScore();
            best.merge(path, score == null ? Double.NaN : score,
                    (a, b) -> Double.isNaN(a) ? b : Double.isNaN(b) ? a : Math.max(a, b));
        }
        List<Double> similarities = best.values().stream()
                .map(score -> Double.isNaN(score) ? null : Math.round(score * 1000) / 1000.0)
                .toList();
        return new TopFiles(List.copyOf(best.keySet()), similarities);
    }

    /** Trims values, drops blanks and duplicates. */
    private static List<String> clean(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }

    private static List<String> lines(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return clean(Arrays.asList(text.split("\n")));
    }

    private EvalQuestionResponse toQuestionResponse(EvalQuestion question) {
        return new EvalQuestionResponse(
                question.getId(),
                question.getQuestion(),
                lines(question.getExpectedPaths()),
                lines(question.getKeywords()),
                question.getCreatedAt());
    }

    private EvalRunResponse toRunResponse(EvalRun run) {
        return new EvalRunResponse(
                run.getId(),
                run.getLabel(),
                run.getRetrievalMode(),
                run.getK(),
                run.getQuestionCount(),
                run.getHitAtK(),
                run.getMrr(),
                run.getAvgChunks(),
                run.getKeywordRecall(),
                parseResults(run.getDetails()),
                run.getCreatedAt());
    }

    private List<EvalQuestionResult> parseResults(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return jsonMapper.readValue(json, new TypeReference<List<EvalQuestionResult>>() {
            });
        } catch (JacksonException ex) {
            return List.of();
        }
    }
}
