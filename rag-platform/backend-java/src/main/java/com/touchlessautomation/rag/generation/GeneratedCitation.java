package com.touchlessautomation.rag.generation;

import com.fasterxml.jackson.annotation.JsonProperty;

record GeneratedCitation(
        String agency,
        @JsonProperty("section_id") String sectionId,
        @JsonProperty("guideline_version") String guidelineVersion,
        @JsonProperty("source_text") String sourceText
) {
}
