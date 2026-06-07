package com.touchlessautomation.rag.retrieval;

import java.util.List;

public record RetrievalResponse(
        String query,
        String agency,
        int topK,
        boolean currentOnly,
        RerankerMetadata reranker,
        List<RetrievalResult> results,
        int fusedCandidateCount,
        int rerankPoolSize
) {
}
