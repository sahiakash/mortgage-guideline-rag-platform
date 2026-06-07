package com.touchlessautomation.rag.retrieval;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

record RerankerRequest(
        String query,
        List<RerankerCandidate> candidates,
        @JsonProperty("top_k") int topK
) {
}
