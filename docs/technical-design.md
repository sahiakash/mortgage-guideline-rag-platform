# Technical Design

> Public-facing engineering design document for developers, architects, and technical reviewers.

## Project Name

Fannie Mae Guideline RAG and DU XML Document Checklist Platform

## Purpose

This document consolidates the technical design for the Java-first mortgage guideline RAG platform and the DU XML based guideline document checklist API.

The design is optimized for regulated mortgage environments where retrieval precision, citation traceability, local deployment, and deterministic validation are more important than creative generation.

## System Overview

The platform ingests mortgage guideline documents into PostgreSQL/pgvector, performs hybrid semantic and lexical retrieval, reranks candidates with a local Python sidecar, expands context through parent chunks, and calls Ollama/Gemma only for final grounded JSON generation.

The DU XML checklist workflow reuses the same retrieval and generation foundation. A secure Java XML parser extracts loan facts from a DU XML file, deterministic trigger logic identifies document topics, trigger-scoped retrieval gathers Selling Guide evidence, and the model generates a structured checklist that is citation-validated before returning.

## High-Level Architecture

```mermaid
flowchart TD
    sellingGuide["Selling Guide PDF"] --> ingestion["Python Ingestion Pipeline"]
    ingestion --> chunks["Parent / Child Chunks"]
    chunks --> embeddings["Semantic Embeddings"]
    embeddings --> postgres["PostgreSQL + pgvector"]

    userQuery["User Query"] --> backend["Spring Boot API"]
    backend --> retrieval["Hybrid Retrieval"]
    postgres --> retrieval
    retrieval --> reranker["Python BGE Reranker Sidecar"]
    reranker --> parentContext["Parent Context Expansion"]
    parentContext --> prompt["Prompt Builder"]
    prompt --> ollama["Ollama / Gemma"]
    ollama --> validation["JSON + Citation Validation"]
    validation --> audit["Audit Log"]
    validation --> answer["Grounded Response"]

    duXml["DU XML File"] --> xmlParser["Secure DU XML Parser"]
    xmlParser --> loanProfile["Loan Profile"]
    loanProfile --> triggers["Document Trigger Builder"]
    triggers --> checklistRetrieval["Optimized Parallel Trigger Retrieval"]
    checklistRetrieval --> evidenceCap["Evidence Cap"]
    evidenceCap --> prompt
```

## Runtime Services

| Service | Port | Responsibility |
|---|---:|---|
| Host Ollama | `11434` | Local LLM runtime for grounded generation |
| `postgres` | `5432` | PostgreSQL database with `pgvector` |
| `rag-backend` | `8088` | Spring Boot API, retrieval orchestration, generation, validation, audit |
| `rag-reranker` | `8101` | Python embedding and BGE reranker sidecar |
| `rag-ingestion` | n/a | Optional batch ingestion profile |

## Repository Layout

```text
rag-platform/
  backend-java/
    src/main/java/com/touchlessautomation/rag/
      retrieval/      Retrieval API and hybrid retrieval pipeline
      generation/     Grounded answer API, Ollama client, prompt, audit
      checklist/      DU XML parser and document checklist workflow
    src/main/resources/db/migration/
      V1__create_rag_schema.sql
  ingestion-python/
    ingestion/        PDF validation, chunking, embeddings, Postgres writes
  reranker-python/
    app/              Embedding and reranking HTTP sidecar
  eval/               Retrieval gold set and evaluation scripts
  docs/               Feature runbooks and endpoint docs
```

## Technology Stack

| Layer | Technology |
|---|---|
| API runtime | Java 21, Spring Boot 3.x |
| Database | PostgreSQL with `pgvector` |
| Vector search | HNSW pgvector cosine search |
| Lexical search | PostgreSQL full-text search |
| Ingestion | Python, PyMuPDF / document parsing utilities |
| Embeddings | `BAAI/bge-m3` |
| Reranking | BGE cross-encoder in Python sidecar |
| Generation | Ollama running `gemma4:e2b` |
| Audit storage | PostgreSQL `mortgage_rag_audit_log` |
| Deployment | Docker Compose RAG profile |

## Data Model

### `mortgage_parent_chunks`

Stores complete legal or guideline context blocks used for final generation and citation review.

Key fields:

- `id`
- `document_name`
- `section_id`
- `agency`
- `guideline_version`
- `effective_date`
- `valid_from`
- `valid_to`
- `is_current`
- `document_revision_hash`
- `source_url`
- `full_text`

### `mortgage_child_chunks`

Stores smaller searchable guideline fragments with embeddings and search metadata.

Key fields:

- `id`
- `parent_id`
- `child_text`
- `embedding`
- `agency`
- `section_id`
- `guideline_version`
- `is_current`
- `table_id`
- `embedding_model`
- `embedding_version`
- `search_text`

Indexes:

- HNSW vector index on `embedding`
- GIN full-text index on `search_text`
- Metadata indexes for agency, section, current flag, and validity fields

### `mortgage_rag_audit_log`

Stores traceable request and response metadata.

Key fields:

- `id`
- `user_query`
- `requested_as_of_date`
- `extracted_metadata`
- `retrieved_child_ids`
- `selected_parent_ids`
- `response`
- `model_name`
- `model_version`
- `created_at`

Checklist requests use synthetic query value `DU_XML_DOCUMENT_CHECKLIST`.

## API Design

### Health

```http
GET /actuator/health
GET http://127.0.0.1:8101/health
```

### Retrieval Only

```http
POST /api/rag/retrieve
Content-Type: application/json
```

Request:

```json
{
  "query": "What are the LTV ratios for a principal residence?",
  "agency": "Fannie_Mae",
  "sectionId": null,
  "topK": 5,
  "currentOnly": true
}
```

Response includes:

- normalized query metadata
- reranker metadata
- retrieved child and parent context
- section IDs
- table IDs
- vector, text, fused, and reranker scores

### Grounded Answer

```http
POST /api/rag/query
Content-Type: application/json
```

Request:

```json
{
  "query": "IRS Form 4506-C age limit",
  "agency": "Fannie_Mae",
  "sectionId": null,
  "topK": 5,
  "currentOnly": true
}
```

Response:

```json
{
  "auditId": 123,
  "answer": "string",
  "decisionBasis": ["string"],
  "citations": [
    {
      "agency": "Fannie_Mae",
      "sectionId": "B3-2-02",
      "guidelineVersion": "2026-05-06",
      "sourceText": "string"
    }
  ],
  "confidence": "high",
  "complianceError": null,
  "model": {
    "provider": "ollama",
    "name": "gemma4:e2b"
  }
}
```

Unsupported or unsafe responses return:

```text
COMPLIANCE ERROR: Scenario parameters not covered within guidelines.
```

### DU XML Document Checklist

```http
POST /api/rag/document-checklist
Content-Type: multipart/form-data
```

Inputs:

| Field | Required | Default | Description |
|---|---|---|---|
| `file` | yes | n/a | DU XML submission |
| `agency` | no | `Fannie_Mae` | Retrieval agency filter |
| `currentOnly` | no | `true` | Current guideline filter |
| `topK` | no | `8` | Retrieval count per trigger |
| `includeEvidence` | no | `true` | Reserved for response shaping |

Response includes:

- `auditId`
- `loanSummary`
- `requiredDocuments`
- `warnings`
- model metadata

## Retrieval Design

### Query Flow

```mermaid
flowchart LR
    request["Request"] --> normalize["Normalize Request"]
    normalize --> embed["Query Embedding"]
    normalize --> fullText["Full-Text Search"]
    embed --> vector["Vector Search"]
    vector --> fusion["RRF / Hybrid Fusion"]
    fullText --> fusion
    fusion --> pool["Candidate Pool"]
    pool --> rerank["BGE Reranker"]
    rerank --> parent["Parent Context Expansion"]
    parent --> response["Retrieval Response"]
```

### Retrieval Rules

- Use semantic vector retrieval for intent matching.
- Use PostgreSQL full-text search for exact terms, percentages, section IDs, and alphanumeric matches.
- Fetch a larger candidate pool than final `topK`.
- Apply RRF-style fusion between vector/text ranking and reranker ranking.
- Return parent context for generation and citation validation.
- Default to current guideline rows using `is_current = true`.

## Grounded Generation Design

### Prompt Rules

The prompt must instruct the model to:

- answer only from selected source blocks
- not use outside knowledge
- not invent overlays, requirements, or citations
- return only valid JSON
- include citations for every factual statement
- use exact source text snippets
- return the controlled compliance error when evidence is insufficient

### Validation Rules

The Java validator must:

- parse JSON safely
- reject missing answer fields
- reject unsupported confidence values
- require citations for supported answers
- verify every citation section exists in retrieved context
- verify or repair cited `sourceText` against selected context
- return controlled fallback for generation or validation failures

## DU XML Checklist Design

### Package

```text
backend-java/src/main/java/com/touchlessautomation/rag/checklist/
```

Core classes:

- `DocumentChecklistController`
- `DocumentChecklistService`
- `DuXmlParser`
- `LoanProfile`
- `LoanSummary`
- `XmlFact`
- `DocumentTrigger`
- `DocumentTriggerBuilder`
- `ChecklistPromptBuilder`
- `ChecklistAnswerValidator`
- `DocumentChecklistResponse`
- `RequiredDocument`
- `DocumentAgeRequirement`
- `ChecklistAuditLogRepository`

### DU XML Parsing

The parser uses Java XML APIs with secure settings:

- namespace-aware parsing
- DTDs disabled
- external entities disabled
- secure processing enabled
- upload size limit
- blank and malformed XML rejection

Extracted fields include:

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
- `ForeignIncomeIndicator`
- `SeasonalIncomeIndicator`

Each fact is stored with:

```json
{
  "xmlPath": "/MESSAGE/DEAL_SETS/DEAL_SET/DEALS/DEAL/LOANS/LOAN/LOAN_DETAIL/LoanPurposeType",
  "field": "LoanPurposeType",
  "value": "Refinance"
}
```

### Loan Profile Normalization

Normalization maps MISMO/DU values into checklist concepts:

- `Purchase` to purchase transaction
- `Refinance` plus `LimitedCashOut` to limited cash-out refinance
- `PrimaryResidence`, `SecondHome`, and `Investment` to occupancy
- `Conventional`, `FHA`, and `VA` to program routing
- `Manufactured` to manufactured housing trigger
- `HELOC` to subordinate financing / liability trigger
- income types to income documentation triggers
- asset types to asset documentation triggers

### Document Trigger Builder

The trigger builder produces deterministic trigger topics such as:

- qualifying income documentation
- IRS Form 4506-C / tax transcript authorization
- overtime income documentation
- bonus income documentation
- bank statement / liquid asset documentation
- retirement asset documentation
- gift fund documentation
- limited cash-out refinance documentation
- HELOC / subordinate financing documentation
- manufactured housing documentation
- project or condo documentation

Each trigger includes:

- category
- topic
- retrieval query
- triggering XML facts

### Checklist Retrieval

The checklist service calls `RetrievalService.retrieve(...)` once per trigger using focused retrieval queries. Unlike the direct `/api/rag/query` path, checklist retrieval uses per-call tuning so the checklist can be fast enough for processor workflows without weakening the standard guideline Q&A path.

Example retrieval queries:

- `What documentation is required for overtime income and how many years or months must be documented?`
- `What are the asset documentation requirements for bank statements and how recent must they be?`
- `When is IRS Form 4506-C required and how long is it valid after completion or signature?`
- `What documents are required for limited cash-out refinance transactions?`
- `What documentation is required for subordinate financing or HELOC on a refinance?`

Retrieved results are merged by child ID before prompt construction and audit persistence.

### Checklist Performance Optimization

The checklist endpoint is synchronous in the current platform scope, so latency must be controlled inside the request path. The largest source of latency was sequential trigger retrieval where every trigger used the default full RAG reranker candidate pool. For C01 purchase XML, this meant multiple sequential BGE reranker calls before a large Ollama prompt.

The implemented optimization strategy is:

- Add `ChecklistProperties` under `rag.checklist`.
- Add `RetrievalTuning` so `RetrievalService.retrieve(...)` can accept per-call retrieval pool overrides.
- Keep default `/api/rag/query` retrieval behavior unchanged.
- Use checklist-specific defaults:
  - `retrievalCandidatePoolSize = 20`
  - `rerankerCandidatePoolSize = 10`
  - `maxParallelRetrievals = 3`
  - `maxEvidenceChunks = 10`
  - `contextCharactersPerChunk = 1200`
- Run trigger-scoped retrieval in parallel using bounded fixed thread pools.
- Merge evidence by child ID in trigger order and stop after the configured maximum evidence chunk count.
- Group overtime and bonus income into the main qualifying-income retrieval query when qualifying income exists, reducing duplicate income retrieval calls.
- Build the checklist prompt with a smaller per-source context window.

This preserves the design principle that retrieval remains trigger scoped, while reducing repeated reranker work and prompt size. A C01 smoke test with `topK=3` returned `HTTP 200`, four required-document items, and completed in approximately 109 seconds after optimization.

### Checklist Prompt Rules

The checklist prompt requires:

- JSON only
- checklist items only from retrieved context
- document age/lookback where explicitly available
- `unknown` for unsupported age, freshness, or as-of-date fields
- citations for each checklist item
- no invented documentation rules
- no unofficial DU conditions

### Checklist Validation

`ChecklistAnswerValidator` validates each generated item independently.

Rules:

- response must be valid JSON
- each item must have document name, category, reason, confidence, and citations
- citation `section_id` must exist in selected retrieval context
- citation `source_text` must appear in or be repairable from selected context
- unsupported age values are downgraded to `unknown`
- invalid checklist items are skipped rather than failing the entire response

## Audit Design

### Grounded Query Audit

`RagQueryService` writes query audit records with:

- user query
- retrieval diagnostics
- retrieved child IDs
- selected parent IDs
- response JSON
- model provider and model version

### Checklist Audit

`DocumentChecklistService` writes checklist audit records with:

- synthetic query `DU_XML_DOCUMENT_CHECKLIST`
- parsed `LoanProfile`
- document triggers
- per-trigger retrieval diagnostics
- merged retrieved child IDs
- selected parent IDs
- checklist response JSON
- model metadata
- warnings and failure reason when applicable

## Error Handling

| Failure | Behavior |
|---|---|
| Blank query | Return bad request |
| Empty retrieval | Return controlled compliance response or checklist warning |
| Reranker timeout | Fall back to fused retrieval where supported |
| Ollama timeout/failure | Return controlled failure response and preserve audit context |
| Malformed model JSON | Reject output and return controlled fallback |
| Citation not in context | Reject answer or skip checklist item |
| Unsupported checklist age field | Replace with `unknown` |
| Blank/malformed DU XML | Return bad request |
| XML with DTD/external entity | Reject XML |

## Configuration

Important runtime variables:

| Variable | Purpose |
|---|---|
| `SERVER_PORT` | Backend API port |
| `SPRING_DATASOURCE_URL` | PostgreSQL JDBC URL |
| `RAG_OLLAMA_BASE_URL` | Ollama endpoint |
| `RAG_OLLAMA_MODEL` | Generation model |
| `RAG_OLLAMA_TIMEOUT_MS` | Generation timeout |
| `RAG_EMBEDDING_PROVIDER` | Query embedding provider |
| `RAG_EMBEDDING_MODEL` | Embedding model metadata |
| `RAG_EMBEDDING_BASE_URL` | Embedding sidecar endpoint |
| `RAG_RERANKER_BASE_URL` | Reranker sidecar endpoint |
| `RAG_RERANKER_ENABLED` | Reranker toggle |
| `RAG_RERANKER_TIMEOUT_MS` | Reranker timeout |
| `RAG_RERANKER_CANDIDATE_POOL_SIZE` | Candidate count sent to reranker |
| `RAG_RERANKER_RETRIEVAL_CANDIDATE_POOL_SIZE` | Candidate count fetched before normal RAG reranking |
| `RAG_CHECKLIST_RETRIEVAL_CANDIDATE_POOL_SIZE` | Checklist-specific candidates fetched per trigger before fusion |
| `RAG_CHECKLIST_RERANKER_CANDIDATE_POOL_SIZE` | Checklist-specific candidates sent to the reranker per trigger |
| `RAG_CHECKLIST_MAX_PARALLEL_RETRIEVALS` | Maximum checklist trigger retrievals run concurrently |
| `RAG_CHECKLIST_MAX_EVIDENCE_CHUNKS` | Maximum merged evidence chunks sent to checklist generation |
| `RAG_CHECKLIST_CONTEXT_CHARACTERS_PER_CHUNK` | Maximum source context characters included per checklist evidence chunk |

## Testing Strategy

### Unit Tests

- Retrieval request normalization.
- Query embedding behavior.
- Reranker client behavior.
- Prompt construction.
- Grounded answer validation.
- Controlled compliance fallback.
- DU XML parser extraction for C01, C04, and C08 samples.
- DU XML parser rejection for malformed XML and external entities.
- Document trigger mapping for income, assets, refinance, HELOC, and manufactured housing.
- Checklist validator citation locking and age grounding.
- Checklist service warnings and audit persistence.

### Evaluation Tests

Gold-set retrieval evaluation should include:

- `IRS Form 4506-C age limit` to `B3-2-02`
- `How long is IRS Form 4506-C valid after signing?` to `B3-2-02`
- `seller contractual obligations` to `A2-1-01`
- `limited cash-out refinance requirements`
- principal residence LTV examples

Metrics:

- recall@k
- MRR
- expected-section hit rate
- citation accuracy
- refusal accuracy

### Smoke Tests

Health:

```bash
curl http://127.0.0.1:8088/actuator/health
curl http://127.0.0.1:8101/health
```

Retrieval:

```bash
curl --location 'http://127.0.0.1:8088/api/rag/retrieve' \
  --header 'Content-Type: application/json' \
  --data '{
    "query": "What are the LTV ratios for a principal residence?",
    "agency": "Fannie_Mae",
    "topK": 5,
    "currentOnly": true
  }'
```

Grounded answer:

```bash
curl --location 'http://127.0.0.1:8088/api/rag/query' \
  --header 'Content-Type: application/json' \
  --data '{
    "query": "IRS Form 4506-C age limit",
    "agency": "Fannie_Mae",
    "topK": 5,
    "currentOnly": true
  }'
```

DU XML checklist:

```bash
curl -X POST http://127.0.0.1:8088/api/rag/document-checklist \
  -F "file=@XML/DI-C04_DU Spec 1.9.1_Refi LCO HELOC.xml" \
  -F "agency=Fannie_Mae" \
  -F "currentOnly=true"
```

## Deployment

### Local Startup

```bash
docker compose -f deploy/docker-compose.rag.yml up -d --build
```

### Backend Rebuild

```bash
docker compose -f deploy/docker-compose.rag.yml up -d --build rag-backend
```

### Selling Guide Ingestion

```bash
cd rag-platform/ingestion-python
PYTHONPATH=. ../../.venv/bin/python -m ingestion.ingest \
  --document ../../Selling-Guide_05-06-26_highlighted_FINAL.pdf \
  --agency Fannie_Mae \
  --version 2026-05-06 \
  --embedding-provider sentence-transformers \
  --embedding-model BAAI/bge-m3 \
  --database-url postgresql://postgres:postgres@localhost:5432/postgres \
  --replace-document
```

## Security And Compliance Considerations

- Do not expose raw LLM output to users.
- Validate all generated JSON before response and audit persistence.
- Keep guideline source IDs and versions attached to every generated answer.
- Reject XML with unsafe parser features.
- Preserve audit records for post-response review.
- Avoid runtime external dependencies in air-gapped deployments.
- Add production RBAC before exposing audit logs or guideline repositories beyond the platform team.

## Known Limitations

- Current scope primarily covers Fannie Mae Selling Guide content.
- FHA/VA XML can parse, but accurate government-loan checklist generation requires dedicated FHA/VA guideline ingestion.
- Checklist output is not official DU Findings.
- Historical as-of-date answers require additional user-facing support beyond current default-current retrieval.
- Production authentication, multi-tenant controls, and enterprise observability remain future hardening work.

