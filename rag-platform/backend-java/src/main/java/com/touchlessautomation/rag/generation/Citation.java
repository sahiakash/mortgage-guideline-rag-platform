package com.touchlessautomation.rag.generation;

public record Citation(
        String agency,
        String sectionId,
        String guidelineVersion,
        String sourceText
) {
}
