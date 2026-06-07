# RAG Platform

Java-first, local/on-premises RAG platform for mortgage guideline retrieval and grounded answer generation.

This repo contains the full implementation for the Fannie Mae Selling Guide platform scope:

- offline PDF ingestion into PostgreSQL/pgvector
- hybrid retrieval with reranking
- grounded answer generation through Ollama
- citation validation and audit logging

The production runtime is orchestrated through Docker Compose in this repo:

`deploy/docker-compose.rag.yml`

## What Is Implemented

The platform is currently implemented through Milestone 6.

| Milestone | Status | What it delivers |
|---|---|---|
| 1 | Done | Spring Boot API shell, Flyway schema, pgvector tables, reranker sidecar shell, Docker Compose integration |
| 2 | Done | Offline Python ingestion for the Selling Guide PDF, parent/child chunking, semantic `BAAI/bge-m3` embeddings, validation and ingest commands |
| 3 | Done | Retrieval API with hybrid vector + full-text search, parent context expansion, version-aware filtering |
| 4 | Done | Python BGE cross-encoder reranker sidecar with Java timeout fallback |
| 5 | Done | Grounded answer API with Ollama, prompt construction, JSON validation, citation locking, compliance fallback, audit logging |
| 6 | Done | DU XML document checklist API with MISMO parser, trigger-based retrieval, checklist generation, citation locking, and audit logging |

### Core Capabilities

- Ingest large guideline PDFs into parent/child chunks
- Preserve section IDs, table IDs, agency, and guideline version metadata
- Retrieve relevant child chunks with hybrid search
- Rerank candidate chunks before generation
- Generate grounded answers only from retrieved context
- Reject unsupported or weakly cited answers with a controlled compliance error
- Persist request/response audit records in PostgreSQL
- Parse DU XML loan submissions into loan profiles and generate guideline-derived document checklists

## Architecture

```text
Selling Guide PDF
    -> ingestion-python
        -> parent chunks + child chunks + embeddings
        -> PostgreSQL/pgvector

User query
    -> backend-java /api/rag/retrieve or /api/rag/query
        -> hybrid retrieval
        -> reranker-python
        -> parent context expansion
        -> Ollama gemma4:e2b
        -> JSON + citation validation
        -> audit log + grounded response
```

### Runtime Services

| Service | Port | Purpose |
|---|---:|---|
| Host Ollama | `11434` | Local LLM runtime for answer generation |
| `postgres` | `5432` | PostgreSQL with pgvector |
| `rag-backend` | `8088` | Spring Boot retrieval and grounded answer API |
| `rag-reranker` | `8101` | Python reranker sidecar |
| `rag-ingestion` | n/a | Optional batch ingestion container/profile |

## Repository Layout

```text
rag-platform/
  backend-java/        Spring Boot API, retrieval, generation, audit logging
  ingestion-python/    PDF validation, chunking, embeddings, Postgres writes
  reranker-python/       Reranker HTTP sidecar
  eval/                  Ingestion validation tests
  README.md              This runbook
```

Related project assets live one level up:

```text
FanniMaeRAG/
  README.md
  docs/
  deploy/docker-compose.rag.yml
  XML/
  Selling-Guide_05-06-26_highlighted_FINAL.pdf
```

## Database Model

Flyway migration: `backend-java/src/main/resources/db/migration/V1__create_rag_schema.sql`

Main tables:

- `mortgage_parent_chunks`: full legal/context blocks
- `mortgage_child_chunks`: searchable child chunks with embeddings and metadata
- `mortgage_rag_audit_log`: request, retrieval, and response audit trail

Important metadata fields:

- `agency`
- `section_id`
- `guideline_version`
- `is_current`
- `table_id`

## API Endpoints

### Health

```bash
curl http://127.0.0.1:8088/actuator/health
curl http://127.0.0.1:8101/health
```

### Retrieval Only

`POST /api/rag/retrieve`

Request body:

```json
{
  "query": "What are the LTV ratios for a principal residence?",
  "agency": "Fannie_Mae",
  "sectionId": null,
  "topK": 5,
  "currentOnly": true
}
```

Returns ranked child chunks, parent context, reranker metadata, and scores. No LLM call is made.

### Grounded Answer

`POST /api/rag/query`

Request body:

```json
{
  "query": "What are the LTV ratios for a principal residence?",
  "agency": "Fannie_Mae",
  "sectionId": null,
  "topK": 5,
  "currentOnly": true
}
```

Returns:

- grounded answer text
- `decisionBasis`
- citations locked to retrieved sections
- confidence
- `auditId`
- controlled compliance error when generation or validation fails

### DU XML Document Checklist

`POST /api/rag/document-checklist`

Upload a DU XML loan application file and receive a guideline-derived required document checklist with citations and document age/lookback fields when supported by retrieved Selling Guide evidence.

This endpoint is **not** an official DU conditions engine. Reconcile the checklist against official DU Findings and lender overlays.

Checklist generation uses separate performance settings from `/api/rag/query`: smaller per-trigger retrieval/reranker pools, bounded parallel trigger retrieval, grouped income triggers, capped merged evidence, and shorter source context per prompt. These changes reduced the C01 purchase XML smoke test from timeout-prone roughly five-minute behavior to about 109 seconds with `topK=3`.

Example:

```bash
curl -X POST http://127.0.0.1:8088/api/rag/document-checklist \
  -F "file=@../XML/DI-C04_DU Spec 1.9.1_Refi LCO HELOC.xml" \
  -F "agency=Fannie_Mae" \
  -F "currentOnly=true"
```

See [../docs/du-xml-document-checklist.md](../docs/du-xml-document-checklist.md) for full request/response details, parsed XML fields, limitations, and sample files.

## Prerequisites

Install locally:

- Docker Desktop or Rancher Desktop
- Java 21
- Maven
- Python 3.11+
- Ollama

Recommended versions/models:

- Spring Boot 3.3.x
- PostgreSQL 16 with pgvector
- Ollama model: `gemma4:e2b`

## One-Time Setup

### 1. Start Ollama on the host

The backend container calls host Ollama through `host.docker.internal`.

```bash
ollama serve
ollama pull gemma4:e2b
curl http://127.0.0.1:11434/api/tags
```

### 2. Create the Python ingestion environment

```bash
cd ingestion-python
python3 -m venv ../../.venv
../../.venv/bin/python -m pip install -r requirements.txt
```

### 3. Start the database and RAG services

From the project root:

```bash
cd ..
docker compose -f deploy/docker-compose.rag.yml up -d --build
```

This starts:

- `postgres_db`
- `rag_backend_java`
- `rag_reranker_python`

### 4. Validate and ingest the Selling Guide

Validate first:

```bash
cd ingestion-python
PYTHONPATH=. ../../.venv/bin/python -m ingestion.validate \
  --pdf ../../Selling-Guide_05-06-26_highlighted_FINAL.pdf \
  --agency Fannie_Mae \
  --version 2026-05-06 \
  --embedding-provider sentence-transformers \
  --embedding-model BAAI/bge-m3 \
  --fail-fast
```

Ingest into Postgres:

```bash
PYTHONPATH=. ../../.venv/bin/python -m ingestion.ingest \
  --document ../../Selling-Guide_05-06-26_highlighted_FINAL.pdf \
  --agency Fannie_Mae \
  --version 2026-05-06 \
  --embedding-provider sentence-transformers \
  --embedding-model BAAI/bge-m3 \
  --database-url postgresql://postgres:postgres@localhost:5432/postgres \
  --replace-document
```

Use the deterministic default only for fast local validation tests. Runtime intent search expects the stored chunk vectors and query vectors to use the same semantic embedding model.

Quick DB sanity check:

```bash
PGPASSWORD=postgres psql -h 127.0.0.1 -p 5432 -U postgres -d postgres \
  -c "SELECT COUNT(*) AS child_chunks FROM mortgage_child_chunks;"

PGPASSWORD=postgres psql -h 127.0.0.1 -p 5432 -U postgres -d postgres \
  -c "SELECT embedding_model, COUNT(*) FROM mortgage_child_chunks GROUP BY embedding_model;"
```

Expected embedding model after semantic ingest: `BAAI/bge-m3` for all child chunks.

## Semantic Intent Search

Natural-language queries should retrieve the correct guideline section without requiring exact Fannie Mae terminology.

Example:

- user query: `IRS Form 4506-C age limit`
- retrieved section: `B3-2-02` (120-day validity language)

Mechanism:

- `BAAI/bge-m3` embeddings for ingestion and query-time sidecar embedding
- hybrid pgvector + PostgreSQL full-text retrieval
- BGE cross-encoder reranking over a 50-candidate pool
- reciprocal-rank-fusion between fusion ranking and reranker ranking

Evaluation gate (run after stack startup and ingest):

```bash
cd ..
python3 eval/evaluate_retrieval.py --base-url http://127.0.0.1:8088
```

All five gold-set cases should `PASS`. Confirm reranker health shows `provider=bge` before running the gate:

```bash
curl http://127.0.0.1:8101/health
```

Retrieval can succeed for colloquial queries even when generation still returns a compliance fallback. Use `/api/rag/retrieve` first when debugging answer quality.

## Start / Restart the Service

### Start everything

```bash
cd ..
docker compose -f deploy/docker-compose.rag.yml up -d --build
```

### Rebuild only the backend after Java changes

```bash
cd ..
docker compose -f deploy/docker-compose.rag.yml up -d --build rag-backend
```

### Stop services

```bash
cd ..
docker compose -f deploy/docker-compose.rag.yml down
```

## Test Cases

Use these in order.

### Test 1: Service health

Expected: both endpoints return `"status":"UP"`.

```bash
curl http://127.0.0.1:8088/actuator/health
curl http://127.0.0.1:8101/health
```

### Test 2: Retrieval smoke test

Expected: JSON with `results[]`, each result containing `childText`, `parentText`, `sectionId`, and reranker metadata.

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

### Test 3: Grounded answer smoke test

Expected: non-empty `answer`, at least one citation, `complianceError: null`.

```bash
curl --location 'http://127.0.0.1:8088/api/rag/query' \
--header 'Content-Type: application/json' \
--data '{
  "query": "What are the LTV ratios for a principal residence?",
  "agency": "Fannie_Mae",
  "topK": 5,
  "currentOnly": true
}'
```

### Test 4: Limited cash-out refinance

Expected: grounded answer with citations. If the query is broad, results may come from a specific limited cash-out subsection rather than a full chapter summary.

```bash
curl --location 'http://127.0.0.1:8088/api/rag/query' \
--header 'Content-Type: application/json' \
--data '{
  "query": "what are requirements for Limited cash-out refinance",
  "agency": "Fannie_Mae",
  "topK": 3,
  "currentOnly": true
}'
```

### Test 5: Section-scoped contractual obligations query

Use this when the user question maps to a known section such as `A2-1-01`.

Expected: grounded answer from `A2-1-01` with citations.

```bash
curl --location 'http://127.0.0.1:8088/api/rag/query' \
--header 'Content-Type: application/json' \
--data '{
  "query": "Summarize A2-1-01 Contractual Obligations for Sellers/Servicers: Role of MSSC, special approvals, lender contract integration, guide amendments, and general contract terms.",
  "agency": "Fannie_Mae",
  "sectionId": "A2-1-01",
  "topK": 5,
  "currentOnly": true
}'
```

Tip: if a broad query fails, first run `/api/rag/retrieve`. If retrieval looks weak, retry with:

- corrected spelling
- higher `topK`
- explicit `sectionId`

### Test 6: Reranker sidecar

Expected: reranked candidate list with higher overlap candidates ranked first.

```bash
curl -X POST http://127.0.0.1:8101/rerank \
  -H "Content-Type: application/json" \
  -d '{
    "query": "LTV ratios for principal residence",
    "top_k": 3,
    "candidates": [
      {"id": 1, "text": "unrelated income text", "score": 0.8},
      {"id": 2, "text": "principal residence maximum LTV ratio", "score": 0.6}
    ]
  }'
```

### Test 7: Audit log verification

After running `/api/rag/query`, inspect the latest audit record:

```bash
PGPASSWORD=postgres psql -h 127.0.0.1 -p 5432 -U postgres -d postgres \
  -c "SELECT id, user_query, extracted_metadata, retrieved_child_ids, response FROM mortgage_rag_audit_log ORDER BY id DESC LIMIT 3;"
```

`extracted_metadata` now includes structured diagnostics:

```json
{
  "agency": "Fannie_Mae",
  "topK": 5,
  "currentOnly": true,
  "retrieval": {
    "fusedCandidateCount": 60,
    "rerankPoolSize": 50,
    "resultCount": 5,
    "embeddingProvider": "sidecar",
    "embeddingModel": "BAAI/bge-m3"
  },
  "reranker": {
    "enabled": true,
    "used": true,
    "timedOut": false,
    "provider": "bge",
    "model": "BAAI/bge-reranker-base"
  },
  "generation": {
    "status": "VALIDATION_FAILED",
    "failureReason": "MISSING_CITATIONS",
    "detail": "Generated answer is missing citations"
  }
}
```

`generation.status` values: `SUCCESS`, `VALIDATION_FAILED`, `GENERATION_FAILED`, `NO_RESULTS`.

### Test 8: Retrieval gold-set evaluation

Expected after semantic embedding ingestion and BGE reranking: all cases pass and `IRS Form 4506-C age limit` hits `B3-2-02`.

```bash
cd ..
python3 eval/evaluate_retrieval.py
```

## Expected Response Shapes

### Successful grounded answer

```json
{
  "auditId": 32,
  "answer": "...",
  "decisionBasis": ["..."],
  "citations": [
    {
      "agency": "Fannie_Mae",
      "sectionId": "B5-2-03",
      "guidelineVersion": "2026-05-06",
      "sourceText": "..."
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

### Controlled compliance fallback

```json
{
  "auditId": 37,
  "answer": "COMPLIANCE ERROR: Scenario parameters not covered within guidelines.",
  "decisionBasis": [],
  "citations": [],
  "confidence": "low",
  "complianceError": "COMPLIANCE ERROR: Scenario parameters not covered within guidelines.",
  "model": {
    "provider": "ollama",
    "name": "gemma4:e2b"
  }
}
```

This does not always mean retrieval failed. Common causes:

- Ollama timeout
- model returned invalid JSON
- model omitted citations
- citation text could not be matched to retrieved context

## Troubleshooting

### `/api/rag/query` returns compliance error

Check backend logs:

```bash
docker logs rag_backend_java 2>&1 | tail -20
```

Common log messages:

- `Generated answer is missing citations`
- `Citation source_text was not present in selected context`
- Ollama timeout or generation failure

First isolate retrieval:

```bash
curl --location 'http://127.0.0.1:8088/api/rag/retrieve' \
--header 'Content-Type: application/json' \
--data '{
  "query": "your question here",
  "agency": "Fannie_Mae",
  "topK": 5,
  "currentOnly": true
}'
```

If retrieval is good but query still fails, retry with:

- `topK: 5` or higher
- explicit `sectionId`
- a more specific query

### Ollama not reachable from backend container

Verify host Ollama is running:

```bash
curl http://127.0.0.1:11434/api/tags
```

Backend expects:

- `OLLAMA_BASE_URL=http://host.docker.internal:11434`
- model `gemma4:e2b`

### Empty retrieval results

Likely causes:

- Selling Guide not ingested
- wrong `agency`
- overly restrictive filters

Check chunk count:

```bash
PGPASSWORD=postgres psql -h 127.0.0.1 -p 5432 -U postgres -d postgres \
  -c "SELECT COUNT(*) FROM mortgage_child_chunks WHERE agency = 'Fannie_Mae';"
```

## Local Development

### Run backend tests

```bash
cd backend-java
mvn test
```

Current backend test coverage includes:

- retrieval request normalization
- query embedding generation
- reranker client behavior
- prompt construction
- grounded answer validation
- controlled compliance fallback in `RagQueryService`

### Run ingestion validation tests

```bash
cd ..
.venv/bin/python -m pytest rag-platform/eval/test_ingestion_validation.py
```

## Generation Safety Rules

The grounded answer path enforces:

- answer only from retrieved SOURCE blocks
- citations must reference retrieved section IDs
- citation text must come from retrieved context
- unsupported scenarios return the exact compliance error phrase

Recent generation improvements:

- stricter prompt instructions for verbatim citation text
- citation repair for close/paraphrased model output
- section-scoped validation rather than only global context matching

## Environment Variables

Backend defaults are in `backend-java/src/main/resources/application.yml`.

Important runtime variables:

| Variable | Default | Purpose |
|---|---|---|
| `SERVER_PORT` | `8088` | API port |
| `SPRING_DATASOURCE_URL` | local Postgres JDBC URL | DB connection |
| `RAG_OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama endpoint |
| `RAG_OLLAMA_MODEL` | `gemma4:e2b` | generation model |
| `RAG_OLLAMA_TIMEOUT_MS` | `180000` | generation timeout |
| `RAG_EMBEDDING_PROVIDER` | `sidecar` | query embedding provider (`sidecar` or `deterministic`) |
| `RAG_EMBEDDING_MODEL` | `BAAI/bge-m3` | embedding model recorded in audit metadata |
| `RAG_EMBEDDING_BASE_URL` | `http://localhost:8101` | embedding sidecar endpoint |
| `RAG_EMBEDDING_TIMEOUT_MS` | `180000` | embedding request timeout |
| `RAG_RERANKER_BASE_URL` | `http://localhost:8101` | reranker sidecar |
| `RAG_RERANKER_ENABLED` | `true` | enable reranking |
| `RAG_RERANKER_TIMEOUT_MS` | `120000` | reranker timeout (full-pool scoring can take 20-30s) |
| `RAG_RERANKER_CANDIDATE_POOL_SIZE` | `50` | candidates sent to reranker |
| `RAG_RERANKER_RETRIEVAL_CANDIDATE_POOL_SIZE` | `60` | candidates fetched from vector/text search before fusion |
| `RAG_CHECKLIST_RETRIEVAL_CANDIDATE_POOL_SIZE` | `20` | checklist-specific candidates fetched per trigger before fusion |
| `RAG_CHECKLIST_RERANKER_CANDIDATE_POOL_SIZE` | `10` | checklist-specific candidates sent to reranker per trigger |
| `RAG_CHECKLIST_MAX_PARALLEL_RETRIEVALS` | `3` | maximum checklist trigger retrievals run concurrently |
| `RAG_CHECKLIST_MAX_EVIDENCE_CHUNKS` | `10` | maximum merged evidence chunks sent to checklist generation |
| `RAG_CHECKLIST_CONTEXT_CHARACTERS_PER_CHUNK` | `1200` | source context characters included per checklist evidence chunk |

Docker Compose uses the `RAG_*` names above so Spring Boot binds them to `application.yml`.

## Recommended Query Patterns

For best results:

- use exact section IDs when known, for example `"sectionId": "A2-1-01"`
- prefer `"topK": 5` over `3` for broad questions
- fix obvious spelling issues in the query
- use `/api/rag/retrieve` first when debugging weak answers
- use `/api/rag/query` only after retrieval looks correct

Examples:

- broad topic: `"What are the LTV ratios for a principal residence?"`
- product-specific: `"what are requirements for Limited cash-out refinance"`
- section-specific: `"Summarize A2-1-01 Contractual Obligations for Sellers/Servicers..."`

## Current Platform Scope

Implemented now:

- Fannie Mae Selling Guide ingestion with `BAAI/bge-m3` vectors
- semantic intent search (sidecar embeddings + BGE reranker + RRF fusion)
- retrieval gold-set evaluation gate (`eval/evaluate_retrieval.py`)
- structured audit diagnostics for retrieval, reranker, and generation failures
- local Ollama generation
- Docker Compose local deployment

Not fully implemented yet:

- production auth/multi-tenant controls
- Freddie/FHA/VA multi-agency ingestion beyond schema support

## Quick Start Checklist

1. Start Ollama and pull `gemma4:e2b`
2. Start Docker Compose RAG profile
3. Validate and ingest the Selling Guide
4. Run health checks on ports `8088` and `8101`
5. Run `/api/rag/retrieve`
6. Run `/api/rag/query`
7. Inspect `mortgage_rag_audit_log`

If all seven steps succeed, the local RAG platform is ready for platform testing.
