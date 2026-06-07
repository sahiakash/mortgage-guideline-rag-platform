package com.touchlessautomation.rag.retrieval;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "rag.embedding")
class EmbeddingProperties {

    private String provider = "sidecar";
    private String model = "BAAI/bge-m3";
    private String baseUrl = "http://localhost:8101";
    private int timeoutMs = 10000;

    String provider() {
        return provider;
    }

    void setProvider(String provider) {
        this.provider = provider;
    }

    String model() {
        return model;
    }

    void setModel(String model) {
        this.model = model;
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
}
