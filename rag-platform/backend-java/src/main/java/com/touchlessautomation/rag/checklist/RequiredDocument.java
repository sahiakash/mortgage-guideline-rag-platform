package com.touchlessautomation.rag.checklist;

import com.touchlessautomation.rag.generation.Citation;

import java.util.List;

public record RequiredDocument(
        String documentName,
        String category,
        boolean required,
        String requiredBecause,
        DocumentAgeRequirement documentAgeRequirement,
        List<XmlFact> triggeringXmlFacts,
        List<String> acceptableAlternatives,
        String confidence,
        List<Citation> citations
) {
}
