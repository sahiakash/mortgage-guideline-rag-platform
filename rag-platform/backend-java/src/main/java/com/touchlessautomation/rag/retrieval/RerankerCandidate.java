package com.touchlessautomation.rag.retrieval;

record RerankerCandidate(
        long id,
        String text,
        double score
) {
}
