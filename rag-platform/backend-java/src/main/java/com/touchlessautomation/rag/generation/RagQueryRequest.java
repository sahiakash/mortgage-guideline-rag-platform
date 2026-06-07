package com.touchlessautomation.rag.generation;

import com.touchlessautomation.rag.retrieval.RetrievalRequest;

public record RagQueryRequest(
        String query,
        String agency,
        String sectionId,
        Integer topK,
        Boolean currentOnly
) {
    RetrievalRequest toRetrievalRequest() {
        return new RetrievalRequest(query, agency, sectionId, topK, currentOnly);
    }
}
