package com.touchlessautomation.rag.generation;

import java.util.List;

public record GroundedAnswerResponse(
        Long auditId,
        String answer,
        List<String> decisionBasis,
        List<Citation> citations,
        String confidence,
        String complianceError,
        ModelMetadata model
) {
    GroundedAnswerResponse withAuditId(long auditId) {
        return new GroundedAnswerResponse(
                auditId,
                answer,
                decisionBasis,
                citations,
                confidence,
                complianceError,
                model
        );
    }

    static GroundedAnswerResponse complianceError(String modelName) {
        return new GroundedAnswerResponse(
                null,
                GeneratedAnswerValidator.COMPLIANCE_ERROR,
                List.of(),
                List.of(),
                "low",
                GeneratedAnswerValidator.COMPLIANCE_ERROR,
                new ModelMetadata("ollama", modelName)
        );
    }
}
