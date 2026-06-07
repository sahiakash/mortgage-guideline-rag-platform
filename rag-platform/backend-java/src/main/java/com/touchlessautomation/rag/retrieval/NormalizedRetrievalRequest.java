package com.touchlessautomation.rag.retrieval;

record NormalizedRetrievalRequest(
        String query,
        String agency,
        String sectionId,
        int topK,
        boolean currentOnly
) {
}
