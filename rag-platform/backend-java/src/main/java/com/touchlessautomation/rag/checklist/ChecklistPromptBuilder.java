package com.touchlessautomation.rag.checklist;

import com.touchlessautomation.rag.retrieval.RetrievalResponse;
import com.touchlessautomation.rag.retrieval.RetrievalResult;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
class ChecklistPromptBuilder {

    String build(LoanProfile profile, List<DocumentTrigger> triggers, RetrievalResponse retrievalResponse) {
        return build(profile, triggers, retrievalResponse, 1_200);
    }

    String build(
            LoanProfile profile,
            List<DocumentTrigger> triggers,
            RetrievalResponse retrievalResponse,
            int contextCharactersPerChunk
    ) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("""
                You are a mortgage guideline document checklist assistant.
                Build a loan-specific required document checklist using only the provided SOURCE blocks and LOAN PROFILE facts.
                Do not use outside knowledge, assumptions, invented overlays, or uncited documentation rules.
                If SOURCE blocks do not support a document requirement, omit that item rather than inventing it.

                Return only valid JSON. Do not wrap the JSON in markdown.
                Use this exact shape:
                {
                  "required_documents": [
                    {
                      "document_name": "string",
                      "category": "Income | Assets | Property | Refinance | Liabilities | Compliance | Other",
                      "required": true,
                      "required_because": "string",
                      "document_age_requirement": {
                        "lookback_period": "string | unknown",
                        "freshness_rule": "string | unknown",
                        "as_of_date_basis": "string | unknown"
                      },
                      "triggering_xml_facts": [
                        { "xml_field": "string", "value": "string" }
                      ],
                      "acceptable_alternatives": ["string"],
                      "confidence": "high | medium | low",
                      "citations": [
                        {
                          "agency": "Fannie_Mae",
                          "section_id": "string",
                          "guideline_version": "string",
                          "source_text": "string"
                        }
                      ]
                    }
                  ],
                  "compliance_error": null
                }

                Checklist rules:
                - Include only documents explicitly supported by SOURCE blocks.
                - Each item must explain why it is required based on LOAN PROFILE or TRIGGER facts.
                - triggering_xml_facts must come from LOAN PROFILE facts when possible.
                - document_age_requirement fields must be copied from SOURCE blocks when explicitly stated.
                - If age, lookback, or freshness is not explicitly stated in cited SOURCE text, use "unknown".
                - Do not invent document age or lookback periods.
                - Every checklist item must include at least one citation.
                - source_text must be copied character-for-character from one SOURCE excerpt or context line.
                - Prefer short source_text values under 300 characters.
                - If no supported checklist items can be produced, set compliance_error to:
                  COMPLIANCE ERROR: Scenario parameters not covered within guidelines.

                LOAN PROFILE:
                """);
        prompt.append(profile.toSummary()).append("\n\n");
        prompt.append("DOCUMENT TRIGGERS:\n");
        for (int index = 0; index < triggers.size(); index++) {
            DocumentTrigger trigger = triggers.get(index);
            prompt.append(index + 1).append(". [").append(trigger.category()).append("] ")
                    .append(trigger.topic()).append(" -> ").append(trigger.retrievalQuery()).append('\n');
        }
        prompt.append("\nSOURCE blocks:\n");

        List<RetrievalResult> results = retrievalResponse.results();
        for (int index = 0; index < results.size(); index++) {
            RetrievalResult result = results.get(index);
            prompt.append("\nSOURCE ").append(index + 1).append(":\n");
            prompt.append("child_id: ").append(result.childId()).append('\n');
            prompt.append("parent_id: ").append(result.parentId()).append('\n');
            prompt.append("agency: ").append(result.metadata().get("agency")).append('\n');
            prompt.append("section_id: ").append(result.sectionId()).append('\n');
            prompt.append("table_id: ").append(result.tableId()).append('\n');
            prompt.append("guideline_version: ").append(result.metadata().get("guidelineVersion")).append('\n');
            prompt.append("excerpt: ").append(citationExcerpt(result)).append("\n");
            prompt.append("context:\n")
                    .append(truncate(contextText(result), Math.max(300, contextCharactersPerChunk)))
                    .append("\n");
        }

        return prompt.toString();
    }

    private static String citationExcerpt(RetrievalResult result) {
        String text = firstNonBlankLine(result.childText());
        if (text.isBlank()) {
            text = firstNonBlankLine(result.parentText());
        }
        return truncate(text, 300).replace("\n[TRUNCATED]", "");
    }

    private static String contextText(RetrievalResult result) {
        if (result.childText() != null && !result.childText().isBlank()) {
            return result.childText();
        }
        return result.parentText() == null ? "" : result.parentText();
    }

    private static String firstNonBlankLine(String text) {
        if (text == null) {
            return "";
        }
        for (String line : text.split("\\R")) {
            if (!line.isBlank()) {
                return line.trim();
            }
        }
        return "";
    }

    private static String truncate(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return text == null ? "" : text;
        }
        return text.substring(0, maxLength) + "\n[TRUNCATED]";
    }
}
