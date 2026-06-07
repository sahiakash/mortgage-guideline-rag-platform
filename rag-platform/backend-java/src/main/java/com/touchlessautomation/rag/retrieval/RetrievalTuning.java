package com.touchlessautomation.rag.retrieval;

public record RetrievalTuning(
        Integer retrievalCandidatePoolSize,
        Integer rerankerCandidatePoolSize
) {
    int retrievalCandidatePoolSizeOrDefault(int defaultValue) {
        return retrievalCandidatePoolSize == null ? defaultValue : Math.max(1, retrievalCandidatePoolSize);
    }

    int rerankerCandidatePoolSizeOrDefault(int defaultValue) {
        return rerankerCandidatePoolSize == null ? defaultValue : Math.max(1, rerankerCandidatePoolSize);
    }
}
