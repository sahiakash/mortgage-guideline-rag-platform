package com.touchlessautomation.rag.generation;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "rag.ollama")
class OllamaProperties {

    private String baseUrl = "http://localhost:11434";
    private String model = "gemma4:e2b";
    private int timeoutMs = 60000;
    private double temperature = 0.0;

    String baseUrl() {
        return baseUrl;
    }

    void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    String model() {
        return model;
    }

    void setModel(String model) {
        this.model = model;
    }

    int timeoutMs() {
        return timeoutMs;
    }

    void setTimeoutMs(int timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    double temperature() {
        return temperature;
    }

    void setTemperature(double temperature) {
        this.temperature = temperature;
    }
}
