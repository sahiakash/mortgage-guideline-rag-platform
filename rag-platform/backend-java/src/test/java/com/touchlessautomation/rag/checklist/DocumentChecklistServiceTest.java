package com.touchlessautomation.rag.checklist;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.touchlessautomation.rag.retrieval.RetrievalRequest;
import com.touchlessautomation.rag.retrieval.RetrievalResponse;
import com.touchlessautomation.rag.retrieval.RetrievalService;
import com.touchlessautomation.rag.retrieval.RetrievalTuning;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentChecklistServiceTest {

    @Test
    void returnsGuidelineDerivedWarningsAndAuditId() throws Exception {
        CapturingChecklistAuditRepository auditLogRepository = new CapturingChecklistAuditRepository();
        DocumentChecklistService service = new DocumentChecklistService(
                new DuXmlParser(),
                new DocumentTriggerBuilder(),
                new StubRetrievalService(),
                new ChecklistPromptBuilder(),
                new StubChecklistModelClient(),
                new ChecklistAnswerValidator(new ObjectMapper()),
                auditLogRepository,
                testChecklistProperties()
        );

        byte[] xmlBytes = Files.readAllBytes(ChecklistTestFixtures.sampleXml(
                "DI-C01_DU Spec 1.9.1_Fixed Primary Attchd.xml"
        ));

        DocumentChecklistResponse response = service.generateChecklist(
                new MockMultipartFile("file", "sample.xml", "application/xml", xmlBytes),
                "Fannie_Mae",
                true,
                8
        );

        assertThat(response.auditId()).isEqualTo(99L);
        assertThat(response.loanSummary().loanPurpose()).isEqualTo("Purchase");
        assertThat(response.warnings())
                .anyMatch(warning -> warning.contains("guideline-derived"))
                .anyMatch(warning -> warning.contains("official DU Findings"));
        assertThat(auditLogRepository.lastUserQuery()).isEqualTo("DU_XML_DOCUMENT_CHECKLIST");
        assertThat(auditLogRepository.lastMetadata()).isNotNull();
    }

    @Test
    void addsGovernmentLoanWarningForFhaSample() throws Exception {
        DocumentChecklistService service = new DocumentChecklistService(
                new DuXmlParser(),
                new DocumentTriggerBuilder(),
                new StubRetrievalService(),
                new ChecklistPromptBuilder(),
                new StubChecklistModelClient(),
                new ChecklistAnswerValidator(new ObjectMapper()),
                new CapturingChecklistAuditRepository(),
                testChecklistProperties()
        );

        byte[] xmlBytes = Files.readAllBytes(ChecklistTestFixtures.sampleXml(
                "DI-FHA03_DU Spec v1.9.1_FHA 203b Purchase.xml"
        ));

        DocumentChecklistResponse response = service.generateChecklist(
                new MockMultipartFile("file", "sample.xml", "application/xml", xmlBytes),
                "Fannie_Mae",
                true,
                8
        );

        assertThat(response.warnings())
                .anyMatch(warning -> warning.toLowerCase().contains("fha/va"));
    }

    private static final class StubRetrievalService extends RetrievalService {
        private StubRetrievalService() {
            super(null, null, null, null);
        }

        @Override
        public RetrievalResponse retrieve(RetrievalRequest request) {
            return ChecklistTestFixtures.irs4506RetrievalResponse();
        }

        @Override
        public RetrievalResponse retrieve(RetrievalRequest request, RetrievalTuning tuning) {
            return ChecklistTestFixtures.irs4506RetrievalResponse();
        }
    }

    private static ChecklistProperties testChecklistProperties() {
        ChecklistProperties properties = new ChecklistProperties();
        properties.setMaxParallelRetrievals(1);
        return properties;
    }

    private static final class StubChecklistModelClient implements ChecklistModelClient {
        @Override
        public String generate(String prompt) {
            return """
                    {
                      "required_documents": [
                        {
                          "document_name": "IRS Form 4506-C",
                          "category": "Compliance",
                          "required": true,
                          "required_because": "Borrower income is used for qualifying.",
                          "document_age_requirement": {
                            "lookback_period": "valid for 120 days after completion (including signature) by the borrower.",
                            "freshness_rule": "unknown",
                            "as_of_date_basis": "unknown"
                          },
                          "triggering_xml_facts": [
                            { "xml_field": "IncomeType", "value": "Base" }
                          ],
                          "acceptable_alternatives": [],
                          "confidence": "high",
                          "citations": [
                            {
                              "agency": "Fannie_Mae",
                              "section_id": "B3-2-02",
                              "guideline_version": "2026-05-06",
                              "source_text": "IRS Form 4506-C is valid for 120 days after completion (including signature) by the borrower."
                            }
                          ]
                        }
                      ],
                      "compliance_error": null
                    }
                    """;
        }

        @Override
        public String modelName() {
            return "gemma4:e2b";
        }
    }

    private static final class CapturingChecklistAuditRepository extends ChecklistAuditLogRepository {
        private String lastUserQuery;
        private ChecklistAuditMetadata lastMetadata;

        private CapturingChecklistAuditRepository() {
            super(null, new ObjectMapper());
        }

        @Override
        long insert(
                String userQuery,
                ChecklistAuditMetadata extractedMetadata,
                RetrievalResponse retrievalResponse,
                DocumentChecklistResponse response,
                String modelName
        ) {
            this.lastUserQuery = userQuery;
            this.lastMetadata = extractedMetadata;
            return 99L;
        }

        String lastUserQuery() {
            return lastUserQuery;
        }

        ChecklistAuditMetadata lastMetadata() {
            return lastMetadata;
        }
    }
}
