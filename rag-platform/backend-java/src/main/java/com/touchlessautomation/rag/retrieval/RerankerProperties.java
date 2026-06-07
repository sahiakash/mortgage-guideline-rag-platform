package com.touchlessautomation.rag.retrieval;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "rag.reranker")
class RerankerProperties {

    private boolean enabled = true;
    private String baseUrl = "http://localhost:8101";
    private int timeoutMs = 1500;
    private int candidatePoolSize = 20;
    private int retrievalCandidatePoolSize = 40;

    boolean enabled() {
        return enabled;
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    String baseUrl() {
        return baseUrl;
    }

    void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    int timeoutMs() {
        return timeoutMs;
    }

    void setTimeoutMs(int timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    int candidatePoolSize() {
        return candidatePoolSize;
    }

    void setCandidatePoolSize(int candidatePoolSize) {
        this.candidatePoolSize = candidatePoolSize;
    }

    int retrievalCandidatePoolSize() {
        return retrievalCandidatePoolSize;
    }

    void setRetrievalCandidatePoolSize(int retrievalCandidatePoolSize) {
        this.retrievalCandidatePoolSize = retrievalCandidatePoolSize;
    }
}
