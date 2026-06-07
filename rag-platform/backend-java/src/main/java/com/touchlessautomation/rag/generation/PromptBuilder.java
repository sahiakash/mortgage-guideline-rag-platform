package com.touchlessautomation.rag.generation;

import com.touchlessautomation.rag.retrieval.RetrievalResponse;
import com.touchlessautomation.rag.retrieval.RetrievalResult;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
class PromptBuilder {

    String build(RagQueryRequest request, RetrievalResponse retrievalResponse) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("""
                You are a mortgage guideline compliance assistant.
                Answer only from the provided SOURCE blocks.
                Do not use outside knowledge, assumptions, invented overlays, or uncited statements.
                If the SOURCE blocks do not explicitly answer the user's scenario, return exactly:
                COMPLIANCE ERROR: Scenario parameters not covered within guidelines.

                Return only valid JSON. Do not wrap the JSON in markdown.
                Use this exact shape:
                {
                  "answer": "string",
                  "decision_basis": ["string"],
                  "citations": [
                    {
                      "agency": "Fannie_Mae",
                      "section_id": "string",
                      "guideline_version": "string",
                      "source_text": "string"
                    }
                  ],
                  "confidence": "high | medium | low",
                  "compliance_error": null
                }

                Citation rules:
                - Use only section_id and guideline_version values shown in SOURCE blocks.
                - Every factual statement in answer must be supported by a citation.
                - source_text must be copied character-for-character from one SOURCE excerpt or context line.
                - Do not paraphrase, summarize, add ellipses, or change punctuation in source_text.
                - Use citation values from the same SOURCE block as the copied source_text.
                - Prefer short source_text values under 300 characters.
                - If you cannot cite the answer, return the exact compliance error.

                User question:
                """);
        prompt.append(request.query()).append("\n\n");
        prompt.append("SOURCE blocks:\n");

        List<RetrievalResult> results = retrievalResponse.results();
        for (int index = 0; index < results.size(); index++) {
            RetrievalResult result = results.get(index);
            String excerpt = citationExcerpt(result);
            prompt.append("\nSOURCE ").append(index + 1).append(":\n");
            prompt.append("child_id: ").append(result.childId()).append('\n');
            prompt.append("parent_id: ").append(result.parentId()).append('\n');
            prompt.append("agency: ").append(result.metadata().get("agency")).append('\n');
            prompt.append("section_id: ").append(result.sectionId()).append('\n');
            prompt.append("table_id: ").append(result.tableId()).append('\n');
            prompt.append("guideline_version: ").append(result.metadata().get("guidelineVersion")).append('\n');
            prompt.append("excerpt: ").append(excerpt).append("\n");
            prompt.append("context:\n").append(truncate(contextText(result), 2_500)).append("\n");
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
        return result.parentText();
    }

    private static String firstNonBlankLine(String value) {
        if (value == null) {
            return "";
        }
        for (String line : value.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isBlank()) {
                return trimmed;
            }
        }
        return "";
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength) + "\n[TRUNCATED]";
    }
}
