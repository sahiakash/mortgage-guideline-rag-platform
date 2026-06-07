package com.touchlessautomation.rag.checklist;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

record GeneratedChecklistItem(
        @JsonProperty("document_name") String documentName,
        String category,
        boolean required,
        @JsonProperty("required_because") String requiredBecause,
        @JsonProperty("document_age_requirement") GeneratedDocumentAgeRequirement documentAgeRequirement,
        @JsonProperty("triggering_xml_facts") List<GeneratedXmlFact> triggeringXmlFacts,
        @JsonProperty("acceptable_alternatives") List<String> acceptableAlternatives,
        String confidence,
        List<ChecklistGeneratedCitation> citations
) {
}
