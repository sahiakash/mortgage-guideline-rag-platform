package com.touchlessautomation.rag.checklist;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "rag.checklist")
class ChecklistProperties {

    private int retrievalCandidatePoolSize = 20;
    private int rerankerCandidatePoolSize = 10;
    private int maxParallelRetrievals = 3;
    private int maxEvidenceChunks = 10;
    private int contextCharactersPerChunk = 1_200;

    int retrievalCandidatePoolSize() {
        return retrievalCandidatePoolSize;
    }

    void setRetrievalCandidatePoolSize(int retrievalCandidatePoolSize) {
        this.retrievalCandidatePoolSize = retrievalCandidatePoolSize;
    }

    int rerankerCandidatePoolSize() {
        return rerankerCandidatePoolSize;
    }

    void setRerankerCandidatePoolSize(int rerankerCandidatePoolSize) {
        this.rerankerCandidatePoolSize = rerankerCandidatePoolSize;
    }

    int maxParallelRetrievals() {
        return maxParallelRetrievals;
    }

    void setMaxParallelRetrievals(int maxParallelRetrievals) {
        this.maxParallelRetrievals = maxParallelRetrievals;
    }

    int maxEvidenceChunks() {
        return maxEvidenceChunks;
    }

    void setMaxEvidenceChunks(int maxEvidenceChunks) {
        this.maxEvidenceChunks = maxEvidenceChunks;
    }

    int contextCharactersPerChunk() {
        return contextCharactersPerChunk;
    }

    void setContextCharactersPerChunk(int contextCharactersPerChunk) {
        this.contextCharactersPerChunk = contextCharactersPerChunk;
    }
}
