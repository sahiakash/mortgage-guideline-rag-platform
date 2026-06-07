# Enterprise RAG Implementation Blueprint: U.S. Mortgage Underwriting Guidelines

> Archived internal planning document. For the current public-facing design, see [../technical-design.md](../technical-design.md).

**Core Engine:** PostgreSQL (`pgvector`)  
**Architecture:** Layout-Aware Hierarchical RAG with Hybrid Retrieval, Cross-Encoder Reranking, and Deterministic Local Inference  
**Target Environment:** Enterprise Mortgage Compliance and Underwriting Systems  
**Compliance Focus:** Auditability, Explainability, Deterministic Retrieval, and Regulatory Traceability  

---

## Executive Architecture Overview

This blueprint defines a production-grade Retrieval-Augmented Generation (RAG) platform for U.S. mortgage underwriting guidelines, including:

- Fannie Mae Selling Guide
- Freddie Mac Seller/Servicer Guide
- FHA Handbook 4000.1
- VA Lender Handbook
- Investor and lender overlays
- AUS findings interpretation guides

The system is engineered for regulated underwriting environments where:

- hallucinations are unacceptable
- every output requires traceable citations
- guideline versions must be historically auditable
- retrieval precision is more important than generative creativity

The implementation is organized into isolated phases so each failure mode can be diagnosed independently. If the system produces an incorrect underwriting rule, teams should be able to determine whether the breakdown occurred during document parsing, retrieval, reranking, parent-context expansion, or final grounded generation.

---

## High-Level Enterprise Architecture

```text
User Query
   |
   v
Java / Spring Boot API
Authentication, Authorization, Audit Entry
   |
   v
Query Understanding and Intent Extraction
   |
   v
Metadata Extraction and Scenario Parsing
   |
   v
Hybrid Retrieval
PostgreSQL Full-Text Search + pgvector
   |
   v
Python Reranking Service
Cross-Encoder Reranking
   |
   v
Rule Aggregation and Parent Expansion
   |
   v
Compliance Engine and Citation Locking
   |
   v
Ollama + Gemma Grounded Generation
   |
   v
Auditable Structured Response
```

---

## Key Enterprise Capabilities

- Parent-child hierarchical chunking
- Table-aware extraction and retrieval
- Hybrid PostgreSQL full-text search plus vector retrieval
- Cross-encoder reranking
- Query understanding and metadata extraction
- Compliance refusal handling
- Citation locking
- Guideline versioning
- Audit logging
- Embedding version tracking
- Governance and security controls
- Evaluation framework
- Structured JSON outputs
- Deterministic local inference pipeline

---

## Recommended Technology Stack

| Layer | Recommended Tools |
|---|---|
| Local LLM Runtime | Ollama |
| Local LLM | Gemma 3 or Gemma 2 via Ollama |
| Embeddings | `bge-m3`, `nomic-embed-text`, or `mxbai-embed-large` |
| Vector DB | PostgreSQL + `pgvector` |
| Lexical Search | PostgreSQL full-text search; optional BM25 extension such as `pg_bm25` |
| PDF Parsing | Python with `unstructured`, PyMuPDF, or Docling |
| Chunking and Ingestion | Python |
| Reranking | Python with BGE Reranker, FlagEmbedding, or FlashRank |
| RAG API Layer | Java with Spring Boot |
| Java RAG Framework | LangChain4j, if a framework is desired |
| Python RAG Framework | LlamaIndex or LangChain, mainly for ingestion/evaluation |
| LLM Invocation | Java Spring Boot calling Ollama HTTP API |
| Observability | OpenTelemetry, Micrometer, Langfuse |
| Audit Storage | PostgreSQL tables |

### Python and Java Responsibility Split

Use Python where the open-source AI and document tooling is strongest, and use Java where enterprise application infrastructure is strongest.

| Responsibility | Recommended Runtime | Reason |
|---|---|---|
| PDF parsing and layout extraction | Python | Best support for `unstructured`, PyMuPDF, Docling, and table extraction |
| Markdown normalization | Python | Easier transformation and inspection of extracted document structure |
| Parent-child chunking | Python | Faster experimentation with tokenization and chunk boundaries |
| Embedding generation | Python or Ollama API | Python gives more model options; Ollama keeps deployment simpler |
| Reranking | Python | BGE rerankers and FlagEmbedding are easiest to run in Python |
| Retrieval API | Java / Spring Boot | Better fit for enterprise service, security, and integration patterns |
| PostgreSQL access | Java / Spring Boot | Production application owns query execution and audit transactions |
| Gemma answer generation | Java / Spring Boot calling Ollama | Keeps the user-facing RAG endpoint in Java |
| Audit logging | Java / Spring Boot | Centralizes compliance logging with the API request lifecycle |
| Evaluation experiments | Python | Easier metrics, notebooks, and offline test harnesses |

### Local Ollama Model Setup

Recommended answer generation model:

```bash
ollama pull gemma3
```

Fallback for smaller machines:

```bash
ollama pull gemma2:9b
```

Recommended embedding model through Ollama:

```bash
ollama pull bge-m3
```

Alternative embedding models:

```bash
ollama pull nomic-embed-text
ollama pull mxbai-embed-large
```

For this mortgage compliance use case, Gemma should only perform final grounded answer generation. Retrieval precision should come from parsing quality, metadata filtering, hybrid search, reranking, parent expansion, and citation locking.

---

## Phase 1: Ingestion and Hierarchical Vector Store Construction

### Objective

Ingest large, complex mortgage guideline documents while preserving multi-level nested lists, bullet points, section hierarchy, and matrix tables. Establish a parent-child relational model that stores small chunks for high-precision retrieval while retaining broader legal context blocks for final generation.

### Technical Implementation Steps

1. **Document preprocessing and layout extraction**
   - Implement this stage in Python.
   - Run a parsing layer such as `unstructured`, PyMuPDF, or Docling to segment source documents into structural elements such as `Title`, `NarrativeText`, `ListItem`, and `Table`.
   - Transform extracted content into Markdown so financial matrix tables retain row and column structure and nested lists retain indentation.
   - Preserve source page numbers, section headings, table captions, and document version metadata.

2. **Hierarchical vector splitting**
   - Implement chunking in Python so token boundaries can be tuned quickly during experimentation.
   - **Parent chunks:** Use approximately `1000 tokens` with `200 tokens` overlap, mapped to full underwriting subsections such as `B3-3.1-01, General Information on Income Analysis`.
   - **Child chunks:** Split parent chunks into precise segments of approximately `200 tokens`.
   - Generate embeddings only for child chunks to optimize semantic matching while keeping parent chunks available for generation context.
   - Use `bge-m3`, `nomic-embed-text`, or `mxbai-embed-large`; do not use Gemma as the embedding model.
   - Do not split a structured table across child chunks unless the complete table is also preserved in the parent context and the child chunk carries a table identifier.
   - If a table exceeds the normal token target, keep it as a table chunk and attach the preceding heading, table caption, page number, and section ID to the chunk metadata.

3. **Metadata enrichment**
   - Tag every parent and child row with structural and compliance metadata:
     - `agency` (`Fannie_Mae`, `Freddie_Mac`, `FHA`, `VA`)
     - `section_id` such as `B3-3.1-01`
     - `document_name`
     - `guideline_version`
     - `effective_date`
     - `valid_from`
     - `valid_to`
     - `is_current`
     - `property_type` (`Single_Family`, `Condo`, `Two_Unit`, `Manufactured`)
     - `occupancy_type` (`Primary`, `Second_Home`, `Investment`)
     - `loan_program`
     - `overlay_source`
     - `table_id`
     - `document_revision_hash`
     - `embedding_model`
     - `embedding_version`

4. **Persistence**
   - Write parent chunks, child chunks, metadata, and embeddings into PostgreSQL.
   - The ingestion pipeline may be a Python CLI or batch job, while the production API remains Java/Spring Boot.

### PostgreSQL Schema Blueprint

```sql
-- Enable pgvector extension
CREATE EXTENSION IF NOT EXISTS vector;

-- Parent Table: Stores broad legal contexts for final LLM synthesis
CREATE TABLE mortgage_parent_chunks (
    id BIGSERIAL PRIMARY KEY,
    document_name VARCHAR(255) NOT NULL,
    section_id VARCHAR(50),
    agency VARCHAR(50) NOT NULL,
    guideline_version VARCHAR(100),
    effective_date DATE,
    valid_from DATE,
    valid_to DATE,
    is_current BOOLEAN DEFAULT TRUE,
    document_revision_hash VARCHAR(128),
    source_url TEXT,
    full_text TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

-- Child Table: Stores fine-grained semantic text blocks for retrieval
CREATE TABLE mortgage_child_chunks (
    id BIGSERIAL PRIMARY KEY,
    parent_id BIGINT REFERENCES mortgage_parent_chunks(id) ON DELETE CASCADE,
    child_text TEXT NOT NULL,
    embedding vector(1024), -- Dimensions must match the selected embedding model
    agency VARCHAR(50) NOT NULL,
    property_type VARCHAR(50) DEFAULT 'ALL',
    occupancy_type VARCHAR(50) DEFAULT 'ALL',
    loan_program VARCHAR(100) DEFAULT 'ALL',
    overlay_source VARCHAR(255),
    section_id VARCHAR(50),
    guideline_version VARCHAR(100),
    effective_date DATE,
    valid_from DATE,
    valid_to DATE,
    is_current BOOLEAN DEFAULT TRUE,
    table_id VARCHAR(100),
    document_revision_hash VARCHAR(128),
    embedding_model VARCHAR(100),
    embedding_version VARCHAR(100),
    search_text TSVECTOR GENERATED ALWAYS AS (to_tsvector('english', child_text)) STORED
);

-- HNSW index for low-latency semantic lookups
CREATE INDEX idx_child_embedding ON mortgage_child_chunks
USING hnsw (embedding vector_cosine_ops);

-- Full-text index for exact lexical matching
CREATE INDEX idx_child_search_text ON mortgage_child_chunks
USING gin (search_text);

-- Indexing for standard structural metadata filters
CREATE INDEX idx_child_metadata ON mortgage_child_chunks (
    agency,
    property_type,
    occupancy_type,
    loan_program,
    section_id,
    is_current
);

-- Index for historical as-of-date retrieval
CREATE INDEX idx_child_validity ON mortgage_child_chunks (
    agency,
    valid_from,
    valid_to,
    is_current
);

-- Audit table for traceability and post-response review
CREATE TABLE mortgage_rag_audit_log (
    id BIGSERIAL PRIMARY KEY,
    user_query TEXT NOT NULL,
    requested_as_of_date DATE,
    extracted_metadata JSONB,
    retrieved_child_ids BIGINT[],
    selected_parent_ids BIGINT[],
    response JSONB,
    model_name VARCHAR(100),
    model_version VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);
```

### Phase 1 Validation Gate

- Confirm parsed Markdown preserves nested lists and matrix tables.
- Confirm every matrix table is preserved as a complete logical unit in at least one parent chunk.
- Confirm table-derived child chunks include `table_id`, section heading, page number, and caption metadata.
- Confirm parent-child links are intact.
- Confirm metadata filters can isolate a specific agency, section, property type, occupancy type, and guideline version.
- Confirm current-version filters never mix retired and active guideline text unless the user explicitly asks for historical guidance.
- Confirm embeddings are reproducible and tagged with model/version metadata.

---

## Phase 2: Querying and Hybrid Retrieval Optimization

### Objective

Isolate the database lookup pipeline from the LLM engine. Validate whether retrieval can correctly identify relevant text fragments using combined lexical search, semantic similarity, and strict SQL metadata filters.

### Technical Implementation Steps

1. **Pipeline isolation**
   - Build the production query execution layer in Java/Spring Boot.
   - The endpoint receives raw user input and returns raw database rows during this phase.
   - Do not allow LLM generation during this phase.

2. **Metadata entity extraction**
   - Implement deterministic metadata extraction in Java for explicit values such as agency, property type, occupancy type, section ID, and loan program.
   - Convert explicit query signals into strict filters.
   - Example: a query containing `FHA`, `Condo`, and `investment property` should map to agency, property type, and occupancy filters before retrieval.

3. **Hybrid search execution**
   - Execute an HNSW vector cosine lookup to capture semantic intent, such as "unstable self-employment revenue".
   - Execute a parallel PostgreSQL full-text search to guarantee exact alphanumeric matches, such as `97%`, `B3-3.1-01`, or `DU`.
   - If BM25 ranking is required, use a PostgreSQL extension such as `pg_bm25`; otherwise describe this component as PostgreSQL full-text search, not stock BM25.
   - Merge and normalize both result sets into a candidate pool of the top `20` to `30` chunks.
   - Use Reciprocal Rank Fusion (RRF) or a weighted scoring model to combine lexical and vector rankings.
   - Keep retrieval SQL and audit logging in Java so every user request is traceable through one service boundary.

4. **Version-aware retrieval**
   - Default all production queries to `is_current = TRUE`.
   - If the user asks an as-of-date question, filter by `valid_from <= requested_as_of_date` and `(valid_to IS NULL OR valid_to >= requested_as_of_date)`.
   - Never merge chunks from multiple guideline versions in a single answer unless the response is explicitly comparing versions.
   - Log the requested as-of date and resolved guideline version in the audit record.

### Phase 2 Validation Gate

- **Test Query:** "Show me DTI requirements for Fannie Mae 2-unit investment loans."
- **Verification Checklist:** Inspect raw rows and confirm that FHA and VA rules do not bleed into the result pool. Verify that the exact DTI paragraph appears somewhere in the top `20` fragments.
- **Versioning Checklist:** Repeat the query with a historical as-of date and confirm the retrieval set uses only guideline text valid on that date.

---

## Phase 3: Cross-Encoder Reranking Integration

### Objective

Increase retrieval precision by using a local cross-encoder to rescore candidate fragments. The reranker should discard semantic drift and move the exact regulatory section into the top results.

### Technical Implementation Steps

1. **Candidate pool interception**
   - Intercept the top `20` to `30` raw text fragments from Phase 2 before generation.

2. **Cross-encoder inference**
   - Implement reranking as a local Python service or Python batch component.
   - Pass the original user question and each candidate text fragment into a local cross-encoder model such as `bge-reranker-large`, `bge-reranker-base`, or a lighter FlashRank runtime.
   - Java/Spring Boot should call this service after initial PostgreSQL retrieval and before parent expansion.

3. **Dynamic rescoring**
   - A cross-encoder performs direct question-to-passage comparison, which is more precise than vector distance alone.

4. **Context truncation**
   - Sort fragments by reranker score and retain the top `3` to `5` elements for parent expansion.

### Phase 3 Validation Gate

- Compare ranking before and after reranking.
- Confirm highly specific underwriting exceptions can outrank generic introductory guideline text.
- Confirm exact rule sections regularly appear in result positions `1` or `2` for known test questions.

---

## Phase 4: Grounded Generation and Compliance Guardrails

### Objective

Connect the optimized retrieval pipeline to Gemma running locally through Ollama. The generation layer must behave like a compliance auditor: grounded, deterministic, citation-bound, and willing to refuse unsupported requests.

### Technical Implementation Steps

1. **Parent context expansion**
   - Take the top reranked child fragments.
   - Pull each fragment's `parent_id`.
   - Fetch corresponding `full_text` from `mortgage_parent_chunks`.
   - Pass parent contexts, child snippets, metadata, and citations into the prompt.
   - Perform this step inside Java/Spring Boot so retrieval, prompt construction, response handling, and audit logging stay in one request transaction.

2. **Rigid system prompt**
   - Instruct the model to answer only from retrieved text.
   - Forbid assumptions, external knowledge, invented overlays, and uncited statements.
   - Require every assertion to map back to source metadata.
   - Use Ollama parameters that reduce randomness, such as low temperature, for repeatable compliance responses.

3. **Output constraints**
   - The model must base answers only on retrieved text.
   - If retrieved text does not contain explicit parameters to answer the question, it must return:

```text
COMPLIANCE ERROR: Scenario parameters not covered within guidelines.
```

   - All assertions must include citations such as:

```text
[Agency: Fannie Mae | Section: B3-3.1-01 | Version: 2025-01]
```

4. **Structured response format**
   - Return responses as JSON for downstream audit, UI rendering, and automated QA.
   - The Java API should validate the JSON shape before returning it to the caller and before writing it to the audit log.

```json
{
  "answer": "string",
  "decision_basis": ["string"],
  "citations": [
    {
      "agency": "Fannie Mae",
      "section_id": "B3-3.1-01",
      "guideline_version": "2025-01",
      "source_text": "string"
    }
  ],
  "confidence": "high | medium | low",
  "compliance_error": null
}
```

### Phase 4 Validation Gate

- **Adversarial Prompting Test:** "What are the credit requirements for a commercial hotel development project using a residential FHA loan?"
- **Verification Checklist:** Confirm the model returns the exact `COMPLIANCE ERROR` phrase instead of manufacturing commercial financing rules. Confirm valid queries map to cited source documentation.

---

## Phase 5: Governance, Evaluation, and Operations

### Objective

Make the RAG system production-ready for enterprise mortgage compliance use cases by adding observability, regression testing, version management, and governance controls.

### Technical Implementation Steps

1. **Evaluation harness**
   - Build a gold-set benchmark of underwriting questions with expected citations.
   - Track retrieval recall, top-k precision, citation accuracy, refusal accuracy, and answer faithfulness.

2. **Observability**
   - Use Langfuse and OpenTelemetry to trace query parsing, retrieval candidates, reranker scores, prompt inputs, model outputs, and latency.
   - Capture separate timings for metadata extraction, vector search, lexical search, reranking, parent expansion, Ollama/Gemma generation, JSON validation, and audit writes.

3. **Version management**
   - Track document versions, effective dates, embedding models, reranker versions, and LLM versions.
   - Reindex changed guidelines deterministically.
   - Treat `is_current`, `valid_from`, and `valid_to` as compliance-critical fields.
   - Require a migration/reindex checklist whenever a new Selling Guide or overlay version is ingested.
   - Keep retired versions queryable for historical audit, but exclude them from current production answers by default.

4. **Audit and compliance controls**
   - Store each user query, extracted metadata, retrieved chunks, selected parent contexts, final response, citations, and model metadata.
   - Support historical replay by guideline version and model version.

5. **Security**
   - Apply role-based access controls for guideline repositories, audit logs, and model outputs.
   - Prevent prompt injection from retrieved content through context delimiters and instruction hierarchy.

6. **Latency budgeting**
   - Define a target response-time budget before production rollout.
   - Suggested local target: metadata extraction under `200 ms`, hybrid retrieval under `500 ms`, reranking under `1500 ms`, parent expansion under `300 ms`, Ollama/Gemma generation under `8000 ms`, and audit write under `200 ms`.
   - If reranking exceeds budget, fall back to the top fused retrieval results and mark the response metadata with `reranker_timeout = true`.
   - If Ollama/Gemma generation exceeds budget, return a controlled timeout response and preserve the retrieval/audit trace for replay.

### Phase 5 Validation Gate

- Confirm every production response can be traced back to source guideline text.
- Confirm historical responses can be replayed against the same document and model versions.
- Confirm refusal behavior is measured and monitored.
- Confirm observability captures retrieval, reranking, generation, and latency metrics.
- Confirm latency budget alerts trigger for slow reranking, slow Ollama generation, and slow PostgreSQL retrieval.

---

## Recommended Use Cases

This architecture is suitable for:

- underwriting copilots
- QC automation
- guideline assistants
- AUS explanation engines
- investor overlay validation
- mortgage compliance systems

The design prioritizes deterministic behavior, auditability, explainability, and legal traceability, which are mandatory requirements in regulated lending environments.
