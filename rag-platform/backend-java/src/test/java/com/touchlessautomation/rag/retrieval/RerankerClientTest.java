package com.touchlessautomation.rag.retrieval;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RerankerClientTest {

    @Test
    void disabledRerankerFallsBackWithoutCallingRemoteService() {
        RerankerProperties properties = new RerankerProperties();
        properties.setEnabled(false);
        RerankerClient client = new RerankerClient(properties);

        List<ScoredCandidate> candidates = List.of(sampleCandidate(1, 0.9), sampleCandidate(2, 0.5));
        RerankerClient.RerankerApplyResult result = client.rerank("LTV ratios", candidates, 1);

        assertThat(result.metadata().enabled()).isFalse();
        assertThat(result.metadata().used()).isFalse();
        assertThat(result.candidates()).hasSize(1);
        assertThat(result.candidates().getFirst().candidate().childId()).isEqualTo(1L);
        assertThat(result.rerankerScores()).isEmpty();
    }

    @Test
    void unreachableRerankerFallsBackToFusedOrder() {
        RerankerProperties properties = new RerankerProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://127.0.0.1:1");
        properties.setTimeoutMs(200);
        RerankerClient client = new RerankerClient(properties);

        List<ScoredCandidate> candidates = List.of(sampleCandidate(1, 0.9), sampleCandidate(2, 0.5));
        RerankerClient.RerankerApplyResult result = client.rerank("LTV ratios", candidates, 2);

        assertThat(result.metadata().timedOut()).isTrue();
        assertThat(result.metadata().used()).isFalse();
        assertThat(result.candidates()).extracting(candidate -> candidate.candidate().childId())
                .containsExactly(1L, 2L);
    }

    private static ScoredCandidate sampleCandidate(long childId, double score) {
        RetrievalCandidate candidate = new RetrievalCandidate(
                childId,
                childId + 100,
                "B2-1.2-01",
                null,
                "principal residence maximum LTV ratio",
                "Fannie_Mae",
                "2026-05-06",
                true,
                score,
                0.0
        );
        return new ScoredCandidate(candidate, score);
    }
}
