package com.touchlessautomation.rag.retrieval;

import java.util.Map;

public record RetrievalResult(
        long childId,
        long parentId,
        String sectionId,
        String tableId,
        double score,
        double vectorScore,
        double textScore,
        Double rerankerScore,
        String childText,
        String parentText,
        Map<String, Object> metadata
) {
}
