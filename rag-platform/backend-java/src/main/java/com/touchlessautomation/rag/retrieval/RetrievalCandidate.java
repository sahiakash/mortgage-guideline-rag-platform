package com.touchlessautomation.rag.retrieval;

record RetrievalCandidate(
        long childId,
        long parentId,
        String sectionId,
        String tableId,
        String childText,
        String agency,
        String guidelineVersion,
        boolean current,
        double vectorScore,
        double textScore
) {
    RetrievalCandidate withTextScore(double newTextScore) {
        return new RetrievalCandidate(
                childId,
                parentId,
                sectionId,
                tableId,
                childText,
                agency,
                guidelineVersion,
                current,
                vectorScore,
                newTextScore
        );
    }

    RetrievalCandidate withVectorScore(double newVectorScore) {
        return new RetrievalCandidate(
                childId,
                parentId,
                sectionId,
                tableId,
                childText,
                agency,
                guidelineVersion,
                current,
                newVectorScore,
                textScore
        );
    }
}
