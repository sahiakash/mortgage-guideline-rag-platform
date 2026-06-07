package com.touchlessautomation.rag.checklist;

import com.fasterxml.jackson.annotation.JsonProperty;

record ChecklistGeneratedCitation(
        String agency,
        @JsonProperty("section_id") String sectionId,
        @JsonProperty("guideline_version") String guidelineVersion,
        @JsonProperty("source_text") String sourceText
) {
}
