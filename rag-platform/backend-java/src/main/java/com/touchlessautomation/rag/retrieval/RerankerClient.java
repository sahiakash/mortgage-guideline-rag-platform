package com.touchlessautomation.rag.retrieval;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
class RerankerClient {

    private final RerankerProperties properties;

    RerankerClient(RerankerProperties properties) {
        this.properties = properties;
    }

    RerankerApplyResult rerank(String query, List<ScoredCandidate> candidates, int topK) {
        if (!properties.enabled() || candidates.isEmpty()) {
            return RerankerApplyResult.fallback(candidates, topK, RerankerMetadata.disabled());
        }

        List<RerankerCandidate> payloadCandidates = candidates.stream()
                .map(candidate -> new RerankerCandidate(
                        candidate.candidate().childId(),
                        candidate.candidate().childText(),
                        candidate.score()
                ))
                .toList();

        try {
            SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
            requestFactory.setConnectTimeout(properties.timeoutMs());
            requestFactory.setReadTimeout(properties.timeoutMs());

            RerankerResponse response = RestClient.builder()
                    .baseUrl(properties.baseUrl())
                    .requestFactory(requestFactory)
                    .build()
                    .post()
                    .uri("/rerank")
                    .body(new RerankerRequest(query, payloadCandidates, topK))
                    .retrieve()
                    .body(RerankerResponse.class);

            if (response == null || response.results() == null || response.results().isEmpty()) {
                return RerankerApplyResult.fallback(
                        candidates,
                        topK,
                        RerankerMetadata.fallback(true, true)
                );
            }

            Map<Long, ScoredCandidate> candidateById = new LinkedHashMap<>();
            for (ScoredCandidate candidate : candidates) {
                candidateById.put(candidate.candidate().childId(), candidate);
            }

            Map<Long, Double> rerankerScores = new LinkedHashMap<>();
            List<ScoredCandidate> reranked = new ArrayList<>();
            for (RerankerCandidate result : response.results()) {
                ScoredCandidate original = candidateById.get(result.id());
                if (original == null) {
                    continue;
                }
                rerankerScores.put(result.id(), result.score());
                reranked.add(original);
            }

            if (reranked.isEmpty()) {
                return RerankerApplyResult.fallback(candidates, topK, RerankerMetadata.fallback(true, true));
            }

            return new RerankerApplyResult(
                    reranked.stream().limit(topK).toList(),
                    rerankerScores,
                    RerankerMetadata.success(response)
            );
        } catch (RestClientException exception) {
            return RerankerApplyResult.fallback(candidates, topK, RerankerMetadata.fallback(true, true));
        }
    }

    record RerankerApplyResult(
            List<ScoredCandidate> candidates,
            Map<Long, Double> rerankerScores,
            RerankerMetadata metadata
    ) {
        static RerankerApplyResult fallback(
                List<ScoredCandidate> candidates,
                int topK,
                RerankerMetadata metadata
        ) {
            return new RerankerApplyResult(
                    candidates.stream().limit(topK).toList(),
                    Map.of(),
                    metadata
            );
        }
    }
}
