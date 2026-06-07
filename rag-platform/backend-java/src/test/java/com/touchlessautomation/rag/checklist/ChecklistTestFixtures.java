package com.touchlessautomation.rag.checklist;

import com.touchlessautomation.rag.retrieval.RerankerMetadata;
import com.touchlessautomation.rag.retrieval.RetrievalResponse;
import com.touchlessautomation.rag.retrieval.RetrievalResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

final class ChecklistTestFixtures {

    private ChecklistTestFixtures() {
    }

    static Path sampleXml(String fileName) {
        Path fromBackend = Path.of("..", "..", "XML", fileName).normalize();
        if (Files.exists(fromBackend)) {
            return fromBackend;
        }
        return Path.of("XML", fileName).normalize();
    }

    static RetrievalResponse irs4506RetrievalResponse() {
        return new RetrievalResponse(
                "When is IRS Form 4506-C required and how long is it valid after signature?",
                "Fannie_Mae",
                8,
                true,
                new RerankerMetadata(true, true, false, "bge", "BAAI/bge-m3", 1.0),
                List.of(new RetrievalResult(
                        101L,
                        201L,
                        "B3-2-02",
                        "B3-2-02-table-1",
                        0.92,
                        0.88,
                        0.75,
                        0.96,
                        "IRS Form 4506-C is valid for 120 days after completion (including signature) by the borrower.",
                        "B3-2-02 Required Documentation. IRS Form 4506-C is valid for 120 days after completion (including signature) by the borrower.",
                        Map.of(
                                "agency", "Fannie_Mae",
                                "guidelineVersion", "2026-05-06",
                                "isCurrent", true
                        )
                )),
                1,
                1
        );
    }

    static LoanProfile minimalPurchaseProfile() {
        return new LoanProfile(
                "DU Spec 1.9.1",
                "C01_v1.9",
                "Purchase",
                null,
                "Conventional",
                "PrimaryResidence",
                "SiteBuilt",
                1,
                "300000.00",
                false,
                false,
                1,
                false,
                false,
                List.of("Base", "Overtime"),
                List.of("CheckingAccount"),
                List.of("Revolving"),
                List.of(
                        new XmlFact("/MESSAGE/LOAN/LoanPurposeType", "LoanPurposeType", "Purchase"),
                        new XmlFact("/MESSAGE/INCOME/IncomeType", "IncomeType", "Base")
                )
        );
    }
}
