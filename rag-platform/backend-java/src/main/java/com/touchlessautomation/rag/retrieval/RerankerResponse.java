package com.touchlessautomation.rag.retrieval;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

record RerankerResponse(
        String model,
        String provider,
        @JsonProperty("elapsed_ms") double elapsedMs,
        List<RerankerCandidate> results
) {
}
