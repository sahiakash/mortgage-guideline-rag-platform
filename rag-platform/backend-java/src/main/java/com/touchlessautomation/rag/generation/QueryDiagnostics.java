package com.touchlessautomation.rag.generation;

import com.touchlessautomation.rag.retrieval.RerankerMetadata;

record QueryDiagnostics(
        String agency,
        String sectionId,
        Integer topK,
        Boolean currentOnly,
        RetrievalDiagnostics retrieval,
        RerankerMetadata reranker,
        GenerationDiagnostics generation
) {
    static QueryDiagnostics success(
            String agency,
            String sectionId,
            Integer topK,
            Boolean currentOnly,
            RetrievalDiagnostics retrieval,
            RerankerMetadata reranker
    ) {
        return new QueryDiagnostics(
                agency,
                sectionId,
                topK,
                currentOnly,
                retrieval,
                reranker,
                new GenerationDiagnostics("SUCCESS", null, null)
        );
    }

    static QueryDiagnostics failure(
            String agency,
            String sectionId,
            Integer topK,
            Boolean currentOnly,
            RetrievalDiagnostics retrieval,
            RerankerMetadata reranker,
            String status,
            GenerationFailureCode failureReason,
            String detail
    ) {
        return new QueryDiagnostics(
                agency,
                sectionId,
                topK,
                currentOnly,
                retrieval,
                reranker,
                new GenerationDiagnostics(
                        status,
                        failureReason == null ? null : failureReason.name(),
                        detail
                )
        );
    }

    record RetrievalDiagnostics(
            int fusedCandidateCount,
            int rerankPoolSize,
            int resultCount,
            String embeddingProvider,
            String embeddingModel
    ) {
    }

    record GenerationDiagnostics(
            String status,
            String failureReason,
            String detail
    ) {
    }
}
