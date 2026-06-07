# Fannie Mae Guideline RAG Platform

![Java](https://img.shields.io/badge/Java-21-blue)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.x-brightgreen)
![Python](https://img.shields.io/badge/Python-3.11-blue)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-pgvector-blue)
![Docker](https://img.shields.io/badge/Docker-Compose-blue)

Local, citation-grounded RAG platform for mortgage guideline search and DU XML-based document checklist generation.

This project demonstrates a production-style architecture for underwriting assistance with hybrid retrieval, reranking, grounded generation, citation locking, and auditability.

Built with Spring Boot, PostgreSQL/pgvector, Python AI sidecars, and local Ollama inference for private and on-premises deployment patterns.

## Who This Is For

- Engineering teams building compliance-sensitive GenAI assistants in mortgage and fintech domains.
- Platform teams that need local-first or on-premises RAG workflows with strong data control.
- Product teams that require citation-backed responses instead of free-form LLM outputs.
- Teams integrating guideline intelligence into underwriting operations and checklist workflows.

## What This Is Not

- Not an official underwriting decision engine.
- Not a replacement for DU Findings, lender overlays, or regulatory interpretation.
- Not a generic chatbot that answers outside retrieved evidence.
- Not a turnkey multi-tenant SaaS product; enterprise hardening such as auth and RBAC is future work.

## Why This Project Matters

Mortgage underwriting guidance is highly regulated. A useful AI assistant in this domain must retrieve the right guideline text, cite its sources, refuse unsupported answers, and preserve an audit trail.

## Core Capabilities

- Fannie Mae Selling Guide ingestion into PostgreSQL/pgvector.
- Hybrid semantic vector search plus PostgreSQL full-text search.
- BGE cross-encoder reranking through a Python sidecar.
- Grounded answer generation through local Ollama/Gemma.
- Citation locking and controlled compliance fallback.
- Semantic intent search for queries such as `IRS Form 4506-C age limit`.
- DU XML document checklist API using deterministic MISMO/DU XML parsing.
- Checklist performance tuning with parallel trigger retrieval and capped evidence.
- Full request/response audit logging.

## Architecture

```mermaid
flowchart TD
    pdf["Selling Guide PDF"] --> ingest["Python Ingestion"]
    ingest --> chunks["Parent/Child Chunks"]
    chunks --> db["PostgreSQL + pgvector"]

    query["User Query"] --> api["Spring Boot API"]
    api --> retrieval["Hybrid Retrieval"]
    db --> retrieval
    retrieval --> reranker["Python BGE Reranker"]
    reranker --> context["Parent Context Expansion"]
    context --> ollama["Ollama / Gemma"]
    ollama --> validator["JSON + Citation Validation"]
    validator --> audit["Audit Log"]
    validator --> response["Grounded Response"]

    duXml["DU XML File"] --> parser["Secure XML Parser"]
    parser --> profile["Loan Profile"]
    profile --> triggers["Document Triggers"]
    triggers --> checklist["Optimized Checklist Retrieval"]
    checklist --> ollama
```

## Tech Stack

| Layer | Technology |
|---|---|
| API | Java 21, Spring Boot |
| Database | PostgreSQL 16, pgvector |
| Ingestion | Python 3.11 |
| Embeddings | `BAAI/bge-m3` |
| Reranker | `BAAI/bge-reranker-base` |
| Generation | Ollama, `gemma4:e2b` |
| Deployment | Docker Compose |
| Testing | JUnit, pytest-style ingestion validation, retrieval gold set |

## APIs

| Endpoint | Purpose |
|---|---|
| `GET /actuator/health` | Backend health |
| `POST /api/rag/retrieve` | Retrieval-only debugging |
| `POST /api/rag/query` | Grounded cited guideline answer |
| `POST /api/rag/document-checklist` | DU XML-based guideline document checklist |

## Quick Start

1. Start Ollama and pull models:

```bash
ollama serve
ollama pull gemma4:e2b
```

2. Copy environment defaults:

```bash
cp .env.example .env
```

3. Start the RAG stack:

```bash
docker compose -f deploy/docker-compose.rag.yml up -d --build
```

4. Validate health:

```bash
curl http://127.0.0.1:8088/actuator/health
curl http://127.0.0.1:8101/health
```

5. Ingest the Selling Guide after placing an allowed source PDF in the project root:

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

> Source guideline PDFs are intentionally ignored by Git. Commit documentation and ingestion code, not proprietary or licensed source documents.

## Source Guideline Reference (Not Committed)

This repository does not include the Fannie Mae Selling Guide PDF.

To run ingestion and end-to-end testing, obtain the guideline document directly from official Fannie Mae sources and use the same version metadata noted below for consistent results.

| Field | Value |
|---|---|
| Document | Fannie Mae Selling Guide |
| Recommended guideline version for this repo | `2026-05-06` |
| Expected local filename | `Selling-Guide_05-06-26_highlighted_FINAL.pdf` |
| Expected local path | Project root |
| Optional integrity check | SHA-256 hash (team-defined) |

## DU XML Test Cases (Local Only, Not Committed)

This repository does not include DU XML scenario files by default.

To test `/api/rag/document-checklist`, download applicable DU XML test cases from official Fannie Mae test resources and place them in the local `XML/` folder.

Recommended local examples:

- `DI-C01_DU Spec 1.9.1_Fixed Primary Attchd.xml`
- `DI-C04_DU Spec 1.9.1_Refi LCO HELOC.xml`
- `DI-C08_DU Spec 1.9.1_Purchase Manufactured.xml`

### Compliance and Licensing Notes

- Do not commit licensed or proprietary guideline PDFs to source control.
- Commit only code, configuration, and reproducible instructions.
- Keep `.gitignore` rules for `*.pdf` enabled.
- Keep DU XML test case files local and out of Git history.

### Reproducible Ingestion and Test Flow

1. Place the guideline PDF at the project root using the expected filename.
2. Run ingestion using the command in the Quick Start section above.
3. Validate service health and run retrieval/query examples from this README.
4. Download DU XML test case files from Fannie Mae resources and place them in the local `XML/` folder.
5. Run checklist testing using those local XML files.

## Example Requests

Retrieval:

```bash
curl --location 'http://127.0.0.1:8088/api/rag/retrieve' \
  --header 'Content-Type: application/json' \
  --data '{
    "query": "IRS Form 4506-C age limit",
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
    "query": "How long is IRS Form 4506-C valid after the borrower signs it?",
    "agency": "Fannie_Mae",
    "topK": 5,
    "currentOnly": true
  }'
```

DU XML checklist:

```bash
curl --location 'http://127.0.0.1:8088/api/rag/document-checklist' \
  --form 'file=@"XML/DI-C01_DU Spec 1.9.1_Fixed Primary Attchd.xml"' \
  --form 'agency="Fannie_Mae"' \
  --form 'currentOnly="true"' \
  --form 'topK="3"' \
  --form 'includeEvidence="true"'
```

## Key Engineering Decisions

- Java/Spring Boot owns production API flow, validation, and audit logging.
- Python is bounded to document ingestion, embeddings, and reranking.
- Gemma/Ollama is used only after retrieval, never as the retrieval engine.
- Answers are accepted only after JSON validation and citation locking.
- DU XML parsing is deterministic Java code, not LLM parsing.
- Checklist retrieval uses smaller candidate pools, bounded parallelism, grouped triggers, and evidence caps to keep synchronous response time practical.

## Performance Note

The DU XML checklist endpoint initially ran multiple trigger retrievals sequentially through the full RAG candidate pool, causing roughly five-minute response times. The optimized checklist path now uses:

- 20 retrieval candidates per trigger
- 10 reranker candidates per trigger
- 3 parallel trigger retrievals
- 10 maximum merged evidence chunks
- 1,200 source context characters per chunk

Measured C01 checklist smoke test: about 109 seconds with `topK=3`, returning `HTTP 200` and four checklist items.

## Documentation

- [docs/README.md](docs/README.md)
- [docs/business-requirements.md](docs/business-requirements.md)
- [docs/technical-design.md](docs/technical-design.md)
- [docs/architecture.md](docs/architecture.md)
- [docs/api-examples.md](docs/api-examples.md)
- [docs/du-xml-document-checklist.md](docs/du-xml-document-checklist.md)
- [docs/performance-decisions.md](docs/performance-decisions.md)
- Internal planning history: [docs/internal/](docs/internal/)

## Postman

Import:

```text
RAG POC API Collection.postman_collection.json
```

The collection includes health, retrieve, grounded query, and DU XML checklist requests.

## Known Limitations

- Current scope is focused on Fannie Mae Selling Guide content.
- FHA/VA XML can parse, but full government-loan checklist accuracy requires dedicated FHA/VA guide ingestion.
- DU XML checklist output is guideline-derived and must be reconciled against official DU Findings and lender overlays.
- Production auth, RBAC, multi-tenancy, and observability dashboards are future hardening items.

