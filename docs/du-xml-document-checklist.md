# DU XML Document Checklist

This endpoint turns a DU XML loan application submission into a **guideline-derived document checklist** using the ingested Fannie Mae Selling Guide RAG.

## Positioning

This is **not** an official DU conditions engine. The API:

1. Parses MISMO/DU XML to infer the loan scenario.
2. Builds deterministic document triggers from parsed loan facts.
3. Retrieves Selling Guide evidence per trigger.
4. Generates a cited checklist with document age/lookback fields when explicitly supported by retrieved guideline text.

Always reconcile the output against official DU Findings, lender overlays, and underwriting review.

## Endpoint

`POST /api/rag/document-checklist`

Content-Type: `multipart/form-data`

| Field | Required | Default | Description |
|---|---|---|---|
| `file` | yes | n/a | DU XML submission file |
| `agency` | no | `Fannie_Mae` | Guideline agency filter for retrieval |
| `currentOnly` | no | `true` | Restrict retrieval to current guideline versions |
| `topK` | no | `8` | Retrieval size per document trigger |
| `includeEvidence` | no | `true` | Reserved for future response shaping |

## Example Request

```bash
curl -X POST http://127.0.0.1:8088/api/rag/document-checklist \
  -F "file=@../XML/DI-C04_DU Spec 1.9.1_Refi LCO HELOC.xml" \
  -F "agency=Fannie_Mae" \
  -F "currentOnly=true"
```

## Example Response Shape

```json
{
  "auditId": 123,
  "loanSummary": {
    "loanPurpose": "Refinance",
    "refinanceType": "LimitedCashOut",
    "mortgageType": "Conventional",
    "occupancy": "PrimaryResidence",
    "constructionMethod": "SiteBuilt",
    "unitCount": 1,
    "incomeTypes": ["Base", "BoarderIncome"],
    "assetTypes": ["CheckingAccount", "RetirementFund"],
    "liabilityTypes": ["HELOC"]
  },
  "requiredDocuments": [
    {
      "documentName": "IRS Form 4506-C",
      "category": "Compliance",
      "required": true,
      "requiredBecause": "Borrower income is used for qualifying.",
      "documentAgeRequirement": {
        "lookbackPeriod": "valid for 120 days after completion (including signature) by the borrower.",
        "freshnessRule": "unknown",
        "asOfDateBasis": "unknown"
      },
      "triggeringXmlFacts": [
        { "xmlPath": "/MESSAGE/.../IncomeType", "field": "IncomeType", "value": "Base" }
      ],
      "acceptableAlternatives": [],
      "confidence": "high",
      "citations": [
        {
          "agency": "Fannie_Mae",
          "sectionId": "B3-2-02",
          "guidelineVersion": "2026-05-06",
          "sourceText": "IRS Form 4506-C is valid for 120 days after completion (including signature) by the borrower."
        }
      ]
    }
  ],
  "warnings": [
    "Checklist is guideline-derived from DU XML input and must be reconciled against official DU Findings and lender overlays."
  ],
  "model": {
    "provider": "ollama",
    "name": "gemma4:e2b"
  }
}
```

## Parsed XML Fields

The parser extracts core MISMO/DU facts including:

- `AboutVersionIdentifier`
- `LoanIdentifier`
- `LoanPurposeType`
- `RefinanceCashOutDeterminationType`
- `MortgageType`
- `BaseLoanAmount`
- `PropertyUsageType`
- `ConstructionMethodType`
- `FinancedUnitCount`
- `PropertyInProjectIndicator`
- `PUDIndicator`
- `BorrowerCount`
- `IncomeType`
- `AssetType`
- `LiabilityType`
- `HELOCMaximumBalanceAmount`
- DU extensions such as `ForeignIncomeIndicator` and `SeasonalIncomeIndicator`

Each extracted value is stored with its XML path for traceability.

## Document Age / Lookback Rules

Age and lookback fields are populated only when the cited Selling Guide excerpt explicitly supports them. Unsupported values are returned as `unknown` rather than invented.

## Performance Tuning

The checklist endpoint remains synchronous in the current platform scope, but it uses checklist-specific performance controls so large DU XML scenarios do not run the same expensive settings as the direct `/api/rag/query` endpoint.

Implemented decisions:

- Trigger retrieval is still focused by document topic, but trigger calls run in parallel with bounded concurrency.
- Checklist retrieval uses smaller candidate pools than the general RAG query path.
- Common income triggers are grouped when possible. For example, overtime and bonus income are included in the main qualifying-income retrieval query instead of always creating separate retrieval passes.
- Merged evidence is capped before prompt construction.
- Source context per evidence chunk is capped before sending the prompt to Ollama.

Runtime defaults:

| Variable | Default | Purpose |
|---|---:|---|
| `RAG_CHECKLIST_RETRIEVAL_CANDIDATE_POOL_SIZE` | `20` | candidates fetched per checklist trigger before fusion |
| `RAG_CHECKLIST_RERANKER_CANDIDATE_POOL_SIZE` | `10` | candidates sent to BGE reranker per checklist trigger |
| `RAG_CHECKLIST_MAX_PARALLEL_RETRIEVALS` | `3` | maximum trigger retrievals running at the same time |
| `RAG_CHECKLIST_MAX_EVIDENCE_CHUNKS` | `10` | maximum merged evidence chunks sent to generation |
| `RAG_CHECKLIST_CONTEXT_CHARACTERS_PER_CHUNK` | `1200` | context characters included per evidence chunk |

Measured smoke result:

- Sample: `DI-C01_DU Spec 1.9.1_Fixed Primary Attchd.xml`
- Request: `topK=3`
- Before optimization: close to five minutes and timeout-prone
- After optimization: about 109 seconds, `HTTP 200`, four checklist items, no generation failure warning

## Audit Logging

Checklist requests are persisted in `mortgage_rag_audit_log` with:

- synthetic query: `DU_XML_DOCUMENT_CHECKLIST`
- parsed loan profile and document triggers
- per-trigger retrieval diagnostics
- merged retrieved child IDs and selected parent IDs
- final checklist JSON response
- model metadata

## Known Limitations

- Conventional DU XML scenarios are the primary MVP target.
- FHA/VA XML may parse, but government-loan documentation accuracy depends on dedicated FHA/VA guide ingestion.
- Checklist items without grounded citations are dropped during validation.
- Final conditions must still come from official DU Findings and lender policy.

## Sample XML Files

Download DU XML test cases from official Fannie Mae test resources and place them locally under `XML/`.

These XML files are for local testing and should not be committed to Git.

Suggested local samples:

- `DI-C01_DU Spec 1.9.1_Fixed Primary Attchd.xml` — purchase, primary residence
- `DI-C04_DU Spec 1.9.1_Refi LCO HELOC.xml` — limited cash-out refinance with HELOC
- `DI-C08_DU Spec 1.9.1_Purchase Manufactured.xml` — manufactured housing purchase
