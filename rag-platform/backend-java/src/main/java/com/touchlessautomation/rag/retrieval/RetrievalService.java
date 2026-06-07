package com.touchlessautomation.rag.retrieval;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class RetrievalService {

    private static final double VECTOR_WEIGHT = 0.70;
    private static final double TEXT_WEIGHT = 0.30;
    private static final int CANDIDATE_MULTIPLIER = 4;
    private static final int RRF_K = 60;
    private static final double FUSION_RRF_WEIGHT = 2.0;
    private static final double RERANKER_RRF_WEIGHT = 1.0;

    private final QueryEmbeddingService queryEmbeddingService;
    private final RetrievalRepository retrievalRepository;
    private final RerankerClient rerankerClient;
    private final RerankerProperties rerankerProperties;

    public RetrievalService(
            QueryEmbeddingService queryEmbeddingService,
            RetrievalRepository retrievalRepository,
            RerankerClient rerankerClient,
            RerankerProperties rerankerProperties
    ) {
        this.queryEmbeddingService = queryEmbeddingService;
        this.retrievalRepository = retrievalRepository;
        this.rerankerClient = rerankerClient;
        this.rerankerProperties = rerankerProperties;
    }

    public RetrievalResponse retrieve(RetrievalRequest request) {
        return retrieve(request, null);
    }

    public RetrievalResponse retrieve(RetrievalRequest request, RetrievalTuning tuning) {
        if (request == null) {
            throw new IllegalArgumentException("request body is required");
        }
        NormalizedRetrievalRequest normalized = request.normalized();
        int retrievalCandidatePoolSize = tuning == null
                ? rerankerProperties.retrievalCandidatePoolSize()
                : tuning.retrievalCandidatePoolSizeOrDefault(rerankerProperties.retrievalCandidatePoolSize());
        int rerankerCandidatePoolSize = tuning == null
                ? rerankerProperties.candidatePoolSize()
                : tuning.rerankerCandidatePoolSizeOrDefault(rerankerProperties.candidatePoolSize());
        int candidateLimit = Math.max(
                Math.max(normalized.topK(), normalized.topK() * CANDIDATE_MULTIPLIER),
                retrievalCandidatePoolSize
        );
        String queryEmbedding = queryEmbeddingService.toVectorLiteral(
                queryEmbeddingService.embed(normalized.query())
        );

        List<RetrievalCandidate> vectorCandidates = retrievalRepository.vectorSearch(
                normalized,
                queryEmbedding,
                candidateLimit
        );
        List<RetrievalCandidate> textCandidates = retrievalRepository.fullTextSearch(normalized, candidateLimit);
        List<ScoredCandidate> fusedCandidates = fuseCandidates(
                vectorCandidates,
                textCandidates,
                normalized.query()
        );

        int rerankPoolSize = Math.max(
                normalized.topK(),
                Math.max(rerankerCandidatePoolSize, normalized.topK() * CANDIDATE_MULTIPLIER)
        );
        List<ScoredCandidate> rerankPool = fusedCandidates.stream()
                .limit(rerankPoolSize)
                .toList();

        int rerankTopK = Math.min(rerankPool.size(), 50);
        RerankerClient.RerankerApplyResult rerankerResult = rerankerClient.rerank(
                normalized.query(),
                rerankPool,
                rerankTopK
        );
        List<ScoredCandidate> topCandidates = reciprocalRankFusion(
                fusedCandidates,
                rerankerResult.candidates(),
                normalized.topK()
        );

        Set<Long> parentIds = topCandidates.stream()
                .map(candidate -> candidate.candidate().parentId())
                .collect(Collectors.toSet());
        Map<Long, ParentContext> parentContexts = retrievalRepository.parentContexts(parentIds);

        List<RetrievalResult> results = topCandidates.stream()
                .map(candidate -> toResult(candidate, parentContexts, rerankerResult.rerankerScores()))
                .toList();

        return new RetrievalResponse(
                normalized.query(),
                normalized.agency(),
                normalized.topK(),
                normalized.currentOnly(),
                rerankerResult.metadata(),
                results,
                fusedCandidates.size(),
                rerankPool.size()
        );
    }

    private List<ScoredCandidate> reciprocalRankFusion(
            List<ScoredCandidate> fusedCandidates,
            List<ScoredCandidate> rerankedCandidates,
            int topK
    ) {
        if (rerankedCandidates.isEmpty()) {
            return fusedCandidates.stream().limit(topK).toList();
        }

        Map<Long, ScoredCandidate> candidateById = new LinkedHashMap<>();
        for (ScoredCandidate candidate : fusedCandidates) {
            candidateById.put(candidate.candidate().childId(), candidate);
        }
        for (ScoredCandidate candidate : rerankedCandidates) {
            candidateById.putIfAbsent(candidate.candidate().childId(), candidate);
        }

        Map<Long, Double> reciprocalRankScores = new LinkedHashMap<>();
        for (int index = 0; index < fusedCandidates.size(); index++) {
            long childId = fusedCandidates.get(index).candidate().childId();
            reciprocalRankScores.merge(
                    childId,
                    FUSION_RRF_WEIGHT / (RRF_K + index + 1),
                    Double::sum
            );
        }
        for (int index = 0; index < rerankedCandidates.size(); index++) {
            long childId = rerankedCandidates.get(index).candidate().childId();
            reciprocalRankScores.merge(
                    childId,
                    RERANKER_RRF_WEIGHT / (RRF_K + index + 1),
                    Double::sum
            );
        }

        return reciprocalRankScores.entrySet().stream()
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .limit(topK)
                .map(entry -> candidateById.get(entry.getKey()))
                .filter(Objects::nonNull)
                .toList();
    }

    private List<ScoredCandidate> fuseCandidates(
            List<RetrievalCandidate> vectorCandidates,
            List<RetrievalCandidate> textCandidates,
            String query
    ) {
        boolean ltvQuery = query != null && query.toLowerCase().contains("ltv");
        Map<Long, RetrievalCandidate> merged = new LinkedHashMap<>();
        for (RetrievalCandidate candidate : vectorCandidates) {
            merged.put(candidate.childId(), candidate);
        }

        double maxTextScore = textCandidates.stream()
                .mapToDouble(RetrievalCandidate::textScore)
                .max()
                .orElse(0.0);

        for (RetrievalCandidate candidate : textCandidates) {
            double normalizedTextScore = maxTextScore == 0.0 ? 0.0 : candidate.textScore() / maxTextScore;
            merged.compute(
                    candidate.childId(),
                    (childId, existing) -> existing == null
                            ? candidate.withTextScore(normalizedTextScore)
                            : existing.withTextScore(normalizedTextScore)
            );
        }

        List<ScoredCandidate> scored = new ArrayList<>();
        for (RetrievalCandidate candidate : merged.values()) {
            double sectionBoost = 0.0;
            if (ltvQuery && candidate.sectionId() != null && candidate.sectionId().startsWith("B2-1.2")) {
                sectionBoost = 0.35;
            }
            double finalScore = (VECTOR_WEIGHT * candidate.vectorScore())
                    + (TEXT_WEIGHT * candidate.textScore())
                    + sectionBoost;
            scored.add(new ScoredCandidate(candidate, round(finalScore)));
        }
        scored.sort(Comparator.comparingDouble(ScoredCandidate::score).reversed());
        return scored;
    }

    private RetrievalResult toResult(
            ScoredCandidate scoredCandidate,
            Map<Long, ParentContext> parentContexts,
            Map<Long, Double> rerankerScores
    ) {
        RetrievalCandidate candidate = scoredCandidate.candidate();
        ParentContext parentContext = parentContexts.get(candidate.parentId());
        Double rerankerScore = rerankerScores.get(candidate.childId());
        return new RetrievalResult(
                candidate.childId(),
                candidate.parentId(),
                candidate.sectionId(),
                candidate.tableId(),
                round(scoredCandidate.score()),
                round(candidate.vectorScore()),
                round(candidate.textScore()),
                rerankerScore == null ? null : round(rerankerScore),
                candidate.childText(),
                parentContext == null ? null : parentContext.fullText(),
                Map.of(
                        "agency", candidate.agency(),
                        "guidelineVersion", candidate.guidelineVersion(),
                        "isCurrent", candidate.current()
                )
        );
    }

    private static double round(double value) {
        return Math.round(value * 100_000_000.0) / 100_000_000.0;
    }
}
