package com.touchlessautomation.rag.retrieval;

import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RetrievalServiceRerankerTest {

    @Test
    void retrieveIncludesRerankerMetadata() {
        RetrievalCandidate candidate = new RetrievalCandidate(
                10L,
                20L,
                "B2-1.2-01",
                null,
                "principal residence maximum LTV ratio",
                "Fannie_Mae",
                "2026-05-06",
                true,
                0.8,
                0.5
        );

        StubRetrievalRepository repository = new StubRetrievalRepository(candidate);
        StubRerankerClient rerankerClient = new StubRerankerClient(
                new RerankerClient.RerankerApplyResult(
                        List.of(new ScoredCandidate(candidate, 0.74)),
                        Map.of(10L, 0.99),
                        new RerankerMetadata(true, true, false, "placeholder-lexical-overlap", "placeholder", 3.5)
                )
        );
        RerankerProperties properties = new RerankerProperties();
        properties.setCandidatePoolSize(20);

        RetrievalService service = new RetrievalService(
                new QueryEmbeddingService(),
                repository,
                rerankerClient,
                properties
        );

        RetrievalResponse response = service.retrieve(
                new RetrievalRequest("LTV ratios for principal residence", "Fannie_Mae", null, 5, true)
        );

        assertThat(response.reranker().used()).isTrue();
        assertThat(response.reranker().model()).isEqualTo("placeholder-lexical-overlap");
        assertThat(response.results()).hasSize(1);
        assertThat(response.results().getFirst().rerankerScore()).isEqualTo(0.99);
        assertThat(response.results().getFirst().parentText()).isEqualTo("parent text");
        assertThat(repository.vectorCandidateLimit()).isEqualTo(40);
        assertThat(rerankerClient.invoked()).isTrue();
    }

    private static final class StubRetrievalRepository extends RetrievalRepository {
        private final RetrievalCandidate candidate;
        private int vectorCandidateLimit;

        private StubRetrievalRepository(RetrievalCandidate candidate) {
            super(null);
            this.candidate = candidate;
        }

        @Override
        List<RetrievalCandidate> vectorSearch(
                NormalizedRetrievalRequest request,
                String queryEmbedding,
                int candidateLimit
        ) {
            this.vectorCandidateLimit = candidateLimit;
            return List.of(candidate);
        }

        @Override
        List<RetrievalCandidate> fullTextSearch(NormalizedRetrievalRequest request, int candidateLimit) {
            return List.of();
        }

        @Override
        Map<Long, ParentContext> parentContexts(Collection<Long> parentIds) {
            return Map.of(20L, new ParentContext(20L, "parent text"));
        }

        private int vectorCandidateLimit() {
            return vectorCandidateLimit;
        }
    }

    private static final class StubRerankerClient extends RerankerClient {
        private final RerankerApplyResult result;
        private boolean invoked;

        private StubRerankerClient(RerankerApplyResult result) {
            super(new RerankerProperties());
            this.result = result;
        }

        @Override
        RerankerApplyResult rerank(String query, List<ScoredCandidate> candidates, int topK) {
            invoked = true;
            return result;
        }

        private boolean invoked() {
            return invoked;
        }
    }
}
