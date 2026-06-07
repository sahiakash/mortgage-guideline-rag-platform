# Java-First Air-Gapped RAG Build Plan

## Context

Base the implementation on [`original-rag-blueprint.md`](original-rag-blueprint.md). The target architecture is greenfield, local/on-premise, air-gapped, and optimized for a team with strong Java/Spring Boot experience.

> Archived internal planning document. For the current public-facing design, see [../technical-design.md](../technical-design.md).

Use Java/Spring Boot as the production application runtime. Use Python as a bounded offline/sidecar runtime for PDF extraction, chunking, embedding generation, reranking, and evaluation where the ecosystem is significantly stronger.

## Target Architecture

```mermaid
flowchart TD
    user[UnderwriterUser] --> springApi[SpringBootRagApi]
    springApi --> auth[AuthAndAudit]
    springApi --> metadata[MetadataExtraction]
    metadata --> retrieval[PostgresHybridRetrieval]
    retrieval --> rerank[PythonRerankerService]
    rerank --> context[ParentContextExpansion]
    context --> ollama[OllamaGemma]
    ollama --> validate[JsonValidationAndCitationLock]
    validate --> audit[PostgresAuditLog]
    validate --> response[GroundedResponse]

    pdfs[GuidelinePdfs] --> ingestion[PythonIngestionPipeline]
    ingestion --> chunks[ParentChildChunks]
    chunks --> embeddings[LocalEmbeddingModel]
    embeddings --> postgres[PostgresPgvector]
    postgres --> retrieval
```

## Implementation Todos

- [ ] Set up the greenfield repo, Docker Compose local stack, PostgreSQL/pgvector, Ollama `gemma4:e2b`, embedding models, and offline dependency strategy.
- [ ] Create database migrations for parent chunks, child chunks, audit logs, versioning fields, table metadata, and indexes.
- [ ] Build the Python PDF ingestion pipeline with Markdown normalization, table preservation, chunking, embeddings, and PostgreSQL writes.
- [ ] Implement Python ingestion validators and pytest suite for Selling Guide PDF metadata, section IDs, tables, parent-child links, versions, and embeddings.
- [ ] Build Spring Boot retrieval APIs with metadata extraction, version-aware filtering, vector/full-text hybrid search, and audit logging.
- [ ] Add a local Python reranker sidecar with Java timeout fallback and reranker metadata in audit records.
- [ ] Integrate Spring Boot with Ollama/Gemma for grounded JSON answers with citation locking and compliance refusal handling.
- [ ] Create gold-set tests for retrieval, reranking, citations, refusals, versioning, table questions, and latency.
- [ ] Package models, dependencies, database setup, and runbooks for repeatable local/on-prem air-gapped deployment.

## Workstream 1: Local Platform Foundation

Set up the on-premise runtime stack first:

- Java 21 and Spring Boot 3.x for the main API.
- PostgreSQL with `pgvector` enabled.
- Ollama installed locally with `gemma4:e2b` for answer generation.
- Local embedding models: `bge-m3` and `nomic-embed-text-v2-moe`.
- Python virtual environment for ingestion, embeddings, reranking, and evaluation.
- Docker Compose as the standard local/on-prem orchestration layer.
- No external runtime dependencies after setup; all models, wheels, jars, and database extensions must be mirrored into an internal artifact location for air-gapped use.

## Workstream 1A: Docker Compose Local Stack

Use Docker Compose to run the core local services consistently across developer machines and on-prem environments.

Recommended services:

| Service | Purpose | Notes |
|---------|---------|-------|
| `postgres` | PostgreSQL database with `pgvector` | Stores parent chunks, child chunks, vectors, metadata, and audit logs |
| Host Ollama | Local LLM runtime | Homebrew-managed Ollama serving `gemma4:e2b` on port 11434 |
| `backend-java` | Spring Boot RAG API | Owns retrieval, audit, prompt construction, Ollama calls, and response validation |
| `reranker-python` | Python reranker sidecar | Runs BGE reranker/FlashRank behind local HTTP API |
| `ingestion-python` | Optional batch/profile service | Runs PDF parsing, chunking, embeddings, and validation jobs |
| `pgadmin` or `adminer` | Optional database inspection | Development-only; disable in hardened deployments |

Compose profiles:

- `core`: `postgres`, `backend-java`, `reranker-python`; backend calls host Ollama
- `ingestion`: enables `ingestion-python`
- `devtools`: enables `pgadmin` or `adminer`
- `eval`: enables evaluation/test containers

Persistent volumes:

- `postgres_data` for database state.
- Host Ollama model store for `gemma4:e2b` and embedding model artifacts.
- `rag_documents` for mounted PDF inputs.
- `rag_outputs` for extracted Markdown, validation reports, and ingestion artifacts.

Network rule:

- Keep all services on an internal Compose network.
- Only expose the Spring Boot API externally by default.
- Expose PostgreSQL, Ollama, and dev tools only for local development.

Air-gapped rule:

- Compose must run from preloaded images and pre-staged model volumes.
- Do not rely on runtime `docker pull`, `ollama pull`, `pip install`, or Maven downloads inside the air-gapped environment.

## Workstream 2: Repository Structure

Create a greenfield mono-repo structure that keeps Java production code separate from Python AI/document tooling:

```text
rag-platform/
  docker-compose.yml
  docker/
    postgres/
    ollama/
    backend-java/
    reranker-python/
  backend-java/
    spring-boot RAG API, retrieval, audit, Ollama client
  ingestion-python/
    PDF parsing, Markdown conversion, chunking, embeddings, validators/
  reranker-python/
    local reranker HTTP service or CLI
  db/
    migrations, pgvector schema, seed scripts
  eval/
    gold-set questions, retrieval tests, compliance tests, test_ingestion_validation.py
  docs/
    architecture notes and runbooks
  models/
    local model manifest only; avoid committing large model binaries
```

## Workstream 3: Database And Versioning Model

Implement PostgreSQL schema from the blueprint with production hardening:

- `mortgage_parent_chunks` for complete legal context.
- `mortgage_child_chunks` for vector-searchable fragments.
- `mortgage_rag_audit_log` for full request traceability.
- `valid_from`, `valid_to`, `is_current`, and `document_revision_hash` for version-safe retrieval.
- `table_id` for preserving matrix-table provenance.
- HNSW vector index, full-text GIN index, metadata indexes, and historical validity indexes.

Add Flyway or Liquibase migrations under the Java project so schema lifecycle is owned by the Spring Boot application.

## Workstream 4: Python Ingestion Pipeline

Build ingestion as an offline Python batch pipeline:

- Parse Fannie Mae/Freddie/FHA/VA PDFs with PyMuPDF, `unstructured`, or Docling.
- Normalize extracted content into Markdown.
- Preserve section hierarchy, page numbers, captions, table identity, and document version.
- Use parent chunks around complete guideline subsections.
- Use child chunks for retrieval, but do not split matrix tables unless the full table remains available in parent context.
- Generate embeddings only for child chunks.
- Insert parent/child rows into PostgreSQL with metadata and embedding version.

Deliverable: a repeatable command such as `python ingest.py --document Selling-Guide.pdf --agency Fannie_Mae --version 2026-05-06`.

### Python Ingestion Validation (Selling Guide)

Run all validators **before** writing to PostgreSQL. First pilot document: [`Selling-Guide_05-06-26_highlighted_FINAL.pdf`](Selling-Guide_05-06-26_highlighted_FINAL.pdf) (1189 pages, published May 6, 2026).

| Validator | What it checks | Example assertion |
|-----------|----------------|-------------------|
| Document metadata | Agency, name, publish date, page count, revision hash | `agency == Fannie_Mae`, `published_date == 2026-05-06`, `page_count >= 1000` |
| Section ID extraction | Formal IDs like `B2-1.2-01`, `A2-4.1-03` | Fewer than 10% of chunks missing `section_id` |
| Table preservation | Markdown tables, `table_id`, heading/caption/page | Table chunks contain `\|`; no split table without parent context |
| Parent-child integrity | Every child has valid `parent_id` and shared metadata | All `parent_id` in parent set |
| Chunk size boundaries | Child token counts (skip oversized table chunks) | Non-table children: 30-350 tokens |
| Version flags | `valid_from`, `valid_to`, `is_current` | Current chunks: `valid_to is None` |
| Embedding dimensions | Match model, e.g. 1024 for `bge-m3` | `len(embedding) == expected_dim` |
| Chunk quality | No empty or duplicate text | Hash dedup per `document_revision_hash` |

Implement under `ingestion-python/validators/` with pytest in `eval/test_ingestion_validation.py`. Gate Milestone 2 on a green validation report for the Selling Guide.

**Selling Guide-specific smoke checks** (sample section IDs from TOC):

- `B2-1.1-01` (Occupancy Types): narrative chunk with correct `section_id`.
- `B2-1.2-01` (LTV Ratios): likely matrix/table chunk with `table_id`.
- `A2-4.1-03` (Electronic Records, 05/06/2026): section effective date parsed into metadata.
- `B3-3.1-01` (Income Analysis): parent chunk spans full subsection; children do not orphan table rows.

**CLI gate:** `python -m ingestion.validate --pdf Selling-Guide_05-06-26_highlighted_FINAL.pdf --fail-fast` must exit 0 before `ingest.py` persists rows.

## Workstream 5: Java Retrieval API

Build Spring Boot APIs around retrieval and audit:

- `POST /api/rag/query` for production grounded answers.
- `POST /api/rag/retrieve` for retrieval-only debugging.
- `GET /api/rag/audit/{id}` for trace inspection.
- `POST /api/admin/documents/reindex` for controlled reindex workflows if needed.

Java should own:

- request validation
- metadata extraction for explicit query values
- current vs historical guideline filtering
- PostgreSQL vector/full-text retrieval
- result fusion using RRF or weighted scoring
- parent context expansion
- prompt construction
- Ollama/Gemma invocation
- JSON validation
- audit log writes

### Milestone 3 Implementation Plan: Java Retrieval-Only API

Milestone 3 proves the retrieval layer over the Milestone 2 ingested Selling Guide data. It should not call the Python reranker or Ollama/Gemma yet.

Primary endpoint:

```http
POST /api/rag/retrieve
Content-Type: application/json
```

Request shape:

```json
{
  "query": "What are the LTV ratios for a principal residence?",
  "agency": "Fannie_Mae",
  "sectionId": null,
  "topK": 10,
  "currentOnly": true
}
```

Response shape:

```json
{
  "query": "What are the LTV ratios for a principal residence?",
  "results": [
    {
      "childId": 123,
      "parentId": 45,
      "sectionId": "B2-1.2-01",
      "tableId": "B2-1.2-01-table-1",
      "score": 0.84,
      "vectorScore": 0.77,
      "textScore": 0.91,
      "childText": "...",
      "parentText": "...",
      "metadata": {
        "agency": "Fannie_Mae",
        "guidelineVersion": "2026-05-06",
        "isCurrent": true
      }
    }
  ]
}
```

Recommended Java package layout:

```text
backend-java/src/main/java/com/touchlessautomation/rag/retrieval/
  RetrievalController.java
  RetrievalService.java
  RetrievalRepository.java
  RetrievalRequest.java
  RetrievalResponse.java
  RetrievalResult.java
  QueryEmbeddingService.java
```

Retrieval flow:

```mermaid
flowchart LR
    request["POST /api/rag/retrieve"] --> validateRequest[ValidateRequest]
    validateRequest --> queryEmbedding[QueryEmbeddingService]
    queryEmbedding --> vectorSearch[PgvectorSearch]
    validateRequest --> textSearch[FullTextSearch]
    vectorSearch --> fusion[WeightedFusion]
    textSearch --> fusion
    fusion --> parentContext[ParentContextExpansion]
    parentContext --> response[RetrievalResponse]
```

Query embedding strategy:

- Implement the Java equivalent of the Milestone 2 deterministic 1024-dimensional hash embedding provider.
- Use this only until the real offline `bge-m3` artifact is staged and both ingestion/query embeddings can use the same model.
- Keep the service behind `QueryEmbeddingService` so the implementation can be swapped later without changing the controller or repository.

Vector search SQL:

```sql
SELECT
    c.id,
    c.parent_id,
    c.section_id,
    c.table_id,
    c.child_text,
    c.embedding <=> CAST(:queryEmbedding AS vector) AS vector_distance
FROM mortgage_child_chunks c
WHERE c.agency = :agency
  AND (:sectionId IS NULL OR c.section_id = :sectionId)
  AND (:currentOnly = false OR c.is_current = true)
ORDER BY c.embedding <=> CAST(:queryEmbedding AS vector)
LIMIT :limit;
```

Convert vector distance into a comparable score:

```text
vectorScore = 1 / (1 + vectorDistance)
```

Full-text search SQL:

```sql
SELECT
    c.id,
    c.parent_id,
    c.section_id,
    c.table_id,
    c.child_text,
    ts_rank_cd(c.search_text, plainto_tsquery('english', :query)) AS text_score
FROM mortgage_child_chunks c
WHERE c.search_text @@ plainto_tsquery('english', :query)
  AND c.agency = :agency
  AND (:sectionId IS NULL OR c.section_id = :sectionId)
  AND (:currentOnly = false OR c.is_current = true)
ORDER BY text_score DESC
LIMIT :limit;
```

Hybrid fusion:

- Start with simple weighted scoring: `finalScore = 0.60 * vectorScore + 0.40 * normalizedTextScore`.
- Merge duplicate child hits from vector and full-text results by `childId`.
- Keep missing scores as `0`.
- Return results sorted by final score.
- Consider replacing this with RRF later if smoke-query quality is weak.

Parent context expansion:

```sql
SELECT *
FROM mortgage_parent_chunks
WHERE id IN (:parentIds);
```

Return both child-level match text and parent-level full context. Child chunks are optimized for retrieval, but parent chunks preserve complete guideline context for later citation and generation milestones.

Minimum filters:

- `agency`
- `sectionId` optional
- `topK` optional with a safe default, such as `10`
- `currentOnly` optional with default `true`

Milestone 3 tests:

- Empty or blank `query` is rejected.
- `QueryEmbeddingService` returns exactly 1024 dimensions.
- Repository vector search can return rows from `mortgage_child_chunks`.
- Repository full-text search can return rows from `search_text`.
- `POST /api/rag/retrieve` returns child and parent context.
- Smoke queries return plausible sections:
  - `B2-1.2-01 LTV ratios`
  - `occupancy types`
  - `income analysis`
  - `electronic records`

Manual test command:

```bash
curl -X POST http://localhost:8088/api/rag/retrieve \
  -H "Content-Type: application/json" \
  -d '{
    "query": "What are the LTV ratios for principal residence?",
    "agency": "Fannie_Mae",
    "topK": 5,
    "currentOnly": true
  }'
```

Definition of done:

- `POST /api/rag/retrieve` works from the Spring Boot API.
- Response includes `childText`, `parentText`, `sectionId`, `tableId`, scores, and guideline metadata.
- Retrieval uses both pgvector similarity and PostgreSQL full-text search.
- Results filter by `agency`, optional `sectionId`, and current rows.
- No Ollama/Gemma dependency is required.
- No Python reranker dependency is required.
- Known Selling Guide smoke queries return useful section IDs from the Milestone 2 ingested data.

## Workstream 6: Reranking Strategy

Start with Python reranking as a local sidecar because BGE rerankers and FlagEmbedding are easiest there.

- Java sends the top 20-30 retrieval candidates to the Python service.
- Python returns reranked top 3-5 candidates with scores.
- Add timeout handling in Java.
- If reranking times out, Java falls back to fused retrieval results and marks `reranker_timeout = true` in response/audit metadata.

Later optimization option: convert reranker to ONNX and run directly in Java if operational simplicity becomes more important than model flexibility.

## Workstream 7: Ollama And Gemma Integration

Use Ollama locally for final answer generation only:

- Pull and stage the `gemma4:e2b` model artifact in the on-prem environment.
- Spring Boot calls Ollama HTTP API.
- Use low-temperature deterministic settings.
- Prompt must require citations, forbid assumptions, and return the exact compliance refusal when context is insufficient.
- Validate generated JSON before returning it.
- Store prompt inputs, selected chunk IDs, citations, model version, and response in audit log.

Gemma should not be the retrieval engine. Retrieval quality should come from parsing, metadata filters, vector search, full-text search, reranking, and parent context expansion.

### Milestone 5 Implementation Plan: Grounded Gemma Answers

Milestone 5 turns the retrieval pipeline into the production answer API. It should use the Milestone 3 hybrid retrieval and Milestone 4 reranked/expanded context, then call Ollama/Gemma only for final grounded answer generation.

Primary endpoint:

```http
POST /api/rag/query
Content-Type: application/json
```

Request shape:

```json
{
  "query": "What are the LTV ratios for a principal residence?",
  "agency": "Fannie_Mae",
  "sectionId": null,
  "topK": 5,
  "currentOnly": true
}
```

Response shape:

```json
{
  "auditId": 123,
  "answer": "string",
  "decisionBasis": ["string"],
  "citations": [
    {
      "agency": "Fannie_Mae",
      "sectionId": "B2-1.2-01",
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

Recommended Java package layout:

```text
backend-java/src/main/java/com/touchlessautomation/rag/generation/
  RagQueryController.java
  RagQueryService.java
  RagQueryRequest.java
  GroundedAnswerResponse.java
  Citation.java
  PromptBuilder.java
  OllamaClient.java
  OllamaProperties.java
  GeneratedAnswerValidator.java
  AuditLogRepository.java
```

Generation flow:

```mermaid
flowchart LR
    request["POST /api/rag/query"] --> validateRequest[ValidateRequest]
    validateRequest --> retrievalPipeline[RetrieveAndRerank]
    retrievalPipeline --> promptBuilder[PromptBuilder]
    promptBuilder --> ollamaClient[OllamaGemmaClient]
    ollamaClient --> jsonValidator[JsonValidation]
    jsonValidator --> citationLock[CitationLock]
    citationLock --> auditWrite[AuditLogWrite]
    auditWrite --> response[GroundedAnswerResponse]
```

Ollama client:

- Read config from environment-backed properties:
  - `OLLAMA_BASE_URL`, default `http://localhost:11434`
  - `OLLAMA_MODEL`, default `gemma4:e2b`
  - `OLLAMA_TIMEOUT_MS`, default `8000`
  - `OLLAMA_TEMPERATURE`, default `0.0`
- Call Ollama HTTP API from Spring Boot.
- Use deterministic settings suitable for compliance answers.
- On timeout, return a controlled error response and still preserve retrieval/audit context where possible.

Prompt construction:

- Include only selected parent contexts and child snippets from the retrieval/reranking result.
- Include metadata for each source: child id, parent id, agency, section id, table id, guideline version, and current flag.
- Instruct Gemma to answer only from the provided context.
- Forbid external knowledge, assumptions, invented overlays, and uncited statements.
- Require exact JSON output matching the response contract.
- Require the exact refusal when context is insufficient:

```text
COMPLIANCE ERROR: Scenario parameters not covered within guidelines.
```

Structured output contract:

```json
{
  "answer": "string",
  "decision_basis": ["string"],
  "citations": [
    {
      "agency": "Fannie_Mae",
      "section_id": "B2-1.2-01",
      "guideline_version": "2026-05-06",
      "source_text": "string"
    }
  ],
  "confidence": "high | medium | low",
  "compliance_error": null
}
```

Validation and citation locking:

- Reject malformed JSON from the model.
- Reject responses with missing required fields.
- Reject unsupported confidence values.
- Require every citation `section_id` to exist in the selected retrieval context.
- Require cited `source_text` to be present in or traceable to the selected parent/child context.
- If validation fails, return a controlled compliance error rather than raw model text.

Audit persistence:

- Insert one row into `mortgage_rag_audit_log` per query.
- Store:
  - original user query
  - extracted/request metadata
  - retrieved child ids
  - selected parent ids
  - reranker metadata
  - Ollama model name/version
  - validated response JSON
  - compliance error, if any
- Return `auditId` in the response.

Tests:

- Prompt builder includes only retrieved context and required citation instructions.
- Ollama client maps request/response payloads correctly.
- JSON validator accepts a valid grounded answer.
- JSON validator rejects malformed JSON, missing citations, and unsupported confidence values.
- Citation lock rejects citations not present in retrieved context.
- `/api/rag/query` returns grounded JSON for an in-scope Selling Guide query.
- `/api/rag/query` returns the exact compliance error for an out-of-scope/adversarial query.
- Audit row is written for success and controlled failure paths.

Manual smoke tests:

```bash
curl http://localhost:11434/api/tags

curl -X POST http://localhost:8088/api/rag/query \
  -H "Content-Type: application/json" \
  -d '{
    "query": "What are the LTV ratios for a principal residence?",
    "agency": "Fannie_Mae",
    "topK": 5,
    "currentOnly": true
  }'

curl -X POST http://localhost:8088/api/rag/query \
  -H "Content-Type: application/json" \
  -d '{
    "query": "What are the credit requirements for a commercial hotel development project using a residential FHA loan?",
    "agency": "Fannie_Mae",
    "topK": 5,
    "currentOnly": true
  }'
```

Definition of done:

- `POST /api/rag/query` returns validated JSON answers.
- Valid answers include citations tied to selected retrieval context.
- Unsupported or out-of-scope questions return the exact compliance error phrase.
- Java calls Ollama/Gemma only after retrieval, reranking, and parent context expansion.
- Audit rows are written for each query.
- Ollama/Gemma timeout or malformed model output does not expose raw unvalidated text.
- `/api/rag/retrieve` remains available as the retrieval-only debugging endpoint.

## Workstream 8: Air-Gapped Deployment Plan

Prepare an offline installation bundle:

- Maven/Gradle dependency cache.
- Python wheels and lock file.
- Docker Compose file, `.env.example`, prebuilt Docker images, and image load scripts.
- PostgreSQL and pgvector packages.
- Ollama binary/package.
- `gemma4:e2b` model artifact.
- `bge-m3` and `nomic-embed-text-v2-moe` embedding model artifacts.
- Reranker model artifact.
- Database migration scripts.
- Smoke-test scripts.

Document how to rebuild the bundle from an internet-connected staging machine and transfer it into the air-gapped environment.

The air-gapped deployment bundle should support:

```bash
docker load -i rag-platform-images.tar
docker compose --profile core up -d
docker compose --profile ingestion run --rm ingestion-python
docker compose --profile eval run --rm eval
```

## Workstream 9: Evaluation And Compliance Testing

Before loading real production documents broadly, build a small test corpus and gold-set:

- known guideline questions with expected section citations
- matrix-table questions
- version/as-of-date questions
- adversarial out-of-scope questions
- ambiguous agency/program questions
- exact-match questions with section IDs and percentages, e.g. `B2-1.2-01`, `97%` LTV where applicable
- ingestion regression: re-run validators after parser/chunker changes

Track:

- retrieval recall@20
- reranked precision@3
- citation accuracy
- refusal accuracy
- answer faithfulness
- latency by pipeline stage

## Workstream 10: Delivery Milestones

Milestone 1: Docker Compose local foundation with PostgreSQL/pgvector, host Ollama `gemma4:e2b`, Spring Boot API shell, Python reranker shell, and database schema.

Milestone 2: Python ingestion for [`Selling-Guide_05-06-26_highlighted_FINAL.pdf`](Selling-Guide_05-06-26_highlighted_FINAL.pdf) with table preservation and all ingestion validators passing.

Milestone 3: Java retrieval-only API with hybrid pgvector/full-text search.

Milestone 4: Python reranker sidecar and Java timeout fallback.

Milestone 5: Ollama/Gemma grounded generation with citation-locked JSON output.

Milestone 6: audit replay, version-aware retrieval, and evaluation dashboard/report.

Milestone 7: air-gapped packaging and deployment runbook.

## Key Design Decisions

- Prefer Java/Spring Boot for the production control plane because the team is strongest there.
- Keep Python bounded to document AI, embedding/reranking, and evaluation tasks.
- Use PostgreSQL as the system of record for chunks, metadata, vectors, and audit logs.
- Use Ollama/Gemma only after retrieval and citation locking.
- Default to `is_current = true`; historical answers require explicit as-of-date handling.
- Preserve tables as complete logical units because mortgage guideline matrices often carry the actual rule logic.

## Open Implementation Defaults

Unless changed later, start with:

- Java 21, Spring Boot 3.x, Maven or Gradle.
- PostgreSQL 16+ with `pgvector`.
- Ollama + `gemma4:e2b` for grounded answer generation.
- `bge-m3` and `nomic-embed-text-v2-moe` for embeddings.
- `bge-reranker-base` first, then `bge-reranker-large` if hardware allows.
- PyMuPDF plus Docling/`unstructured` comparison during ingestion spike.
- RRF for lexical/vector result fusion.
- JSON response contract validated by Java before audit persistence.
- Docker Compose for local/on-prem orchestration of PostgreSQL, Spring Boot, Python reranker, ingestion, and evaluation services, with host Ollama used for generation.
