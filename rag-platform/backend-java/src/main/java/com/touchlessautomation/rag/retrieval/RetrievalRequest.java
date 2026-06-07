package com.touchlessautomation.rag.retrieval;

public record RetrievalRequest(
        String query,
        String agency,
        String sectionId,
        Integer topK,
        Boolean currentOnly
) {
    static final String DEFAULT_AGENCY = "Fannie_Mae";
    static final int DEFAULT_TOP_K = 10;
    static final int MAX_TOP_K = 50;

    NormalizedRetrievalRequest normalized() {
        String normalizedQuery = query == null ? "" : query.trim();
        String normalizedAgency = agency == null || agency.isBlank() ? DEFAULT_AGENCY : agency.trim();
        String normalizedSectionId = sectionId == null || sectionId.isBlank() ? null : sectionId.trim();
        int normalizedTopK = topK == null ? DEFAULT_TOP_K : Math.max(1, Math.min(topK, MAX_TOP_K));
        boolean normalizedCurrentOnly = currentOnly == null || currentOnly;

        if (normalizedQuery.isBlank()) {
            throw new IllegalArgumentException("query must not be blank");
        }

        return new NormalizedRetrievalRequest(
                normalizedQuery,
                normalizedAgency,
                normalizedSectionId,
                normalizedTopK,
                normalizedCurrentOnly
        );
    }
}
