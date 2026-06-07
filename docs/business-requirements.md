# Business Requirements

> Public-facing product and scope document for external reviewers, hiring managers, and stakeholders.

## Project Name

Fannie Mae Guideline RAG and DU XML Document Checklist Platform

## Executive Summary

This project delivers a local, Java-first Retrieval-Augmented Generation platform for mortgage guideline search, grounded question answering, and DU XML based document checklist generation.

The system ingests the Fannie Mae Selling Guide into a structured PostgreSQL/pgvector knowledge base, retrieves relevant guideline text using semantic and lexical search, reranks evidence with a local cross-encoder sidecar, and generates citation-locked answers through a local Ollama/Gemma model.

The platform also supports a DU XML document checklist workflow. A DU XML loan application submission is parsed into a normalized loan profile, deterministic document triggers are generated from the loan facts, and the existing RAG system is used to produce a cited, guideline-derived document checklist. This checklist is not an official Desktop Underwriter conditions engine and must be reconciled against official DU Findings, lender overlays, and underwriting review.

## Business Objectives

- Provide mortgage processors, underwriters, and QC users with fast access to cited Fannie Mae Selling Guide answers.
- Reduce manual guideline lookup time for common underwriting questions.
- Improve explainability by tying every answer and checklist item back to source guideline sections.
- Support semantic intent search so users do not need exact Selling Guide terminology.
- Generate early, loan-specific document checklists from DU XML data already present in the loan workflow.
- Preserve auditability for regulated mortgage compliance environments.
- Run locally or on-premises with no required external runtime dependencies after setup.

## Business Problem

Mortgage guideline research is time-consuming and sensitive to exact terminology. Users may ask in plain language, while guideline language uses formal terms such as validity period, limited cash-out refinance, or Form 4506-C documentation.

Traditional keyword search can miss relevant evidence, and general-purpose LLM responses are unacceptable unless grounded in cited regulatory or investor source text. Processors also need an early view of required documents and freshness requirements, but official DU Findings and lender conditions may not be reconciled until later in the process.

This platform addresses these problems by combining local semantic retrieval, citation-locked generation, and DU XML driven checklist generation.

## In Scope

- Ingest the Fannie Mae Selling Guide into a searchable RAG knowledge base.
- Preserve section IDs, guideline versions, table IDs, and parent-child context.
- Provide retrieval-only search through `POST /api/rag/retrieve`.
- Provide grounded cited answers through `POST /api/rag/query`.
- Support semantic intent search with `BAAI/bge-m3` embeddings and BGE reranking.
- Persist audit records for queries, retrieval context, diagnostics, model metadata, and responses.
- Provide DU XML document checklist generation through `POST /api/rag/document-checklist`.
- Parse conventional DU XML samples into normalized loan profiles.
- Generate deterministic checklist triggers from loan facts.
- Return cited checklist items with document age/lookback fields when supported by retrieved guideline evidence.
- Return `unknown` for unsupported document age or freshness fields.
- Warn users that checklist output is guideline-derived and not official DU Findings.

## Out of Scope

- Acting as an official Desktop Underwriter conditions engine.
- Replacing underwriter judgment, lender overlays, or official AUS Findings.
- Production authentication, authorization, and multi-tenant controls for the current platform scope.
- Full Freddie Mac, FHA, VA, and investor overlay ingestion beyond schema and future routing support.
- Legal approval of generated checklist content without business review.
- LLM-based XML parsing. XML parsing must remain deterministic.
- Domain synonym expansion and LLM query rewriting for the current semantic intent phase.

## Stakeholders

- Mortgage processors who need an early document checklist.
- Underwriters who need cited guideline answers.
- Quality control and audit teams who need traceable evidence.
- Engineering teams responsible for local/on-premises deployment.
- Compliance and policy teams responsible for validating source guideline behavior.
- Operations teams responsible for database, model, and service availability.

## Users And Use Cases

### Guideline Search User

The user asks a natural-language mortgage guideline question and receives a cited answer or a controlled compliance fallback.

Example:

```text
IRS Form 4506-C age limit
```

Expected behavior:

- Retrieve Fannie Mae section `B3-2-02`.
- Return the 120-day validity answer only if supported by retrieved evidence.
- Include citations tied to selected guideline context.

### Retrieval Debug User

The user calls retrieval-only search to inspect which guideline chunks were found before involving the LLM.

Expected behavior:

- Return ranked child chunks, parent context, scores, section IDs, and reranker metadata.
- Avoid LLM generation.

### Processor Checklist User

The user uploads a DU XML file and receives a loan-specific, guideline-derived checklist.

Expected behavior:

- Parse DU XML into loan facts.
- Identify document triggers for income, assets, liabilities, refinance, property, and compliance categories.
- Retrieve Selling Guide evidence for each trigger.
- Return checklist items with reasons, citations, triggering XML facts, and document age/lookback information when explicitly supported.
- Include a warning that final conditions must be reconciled against official DU Findings and lender overlays.

## Functional Requirements

### Guideline Ingestion

- The system must ingest the Fannie Mae Selling Guide PDF.
- The system must preserve section hierarchy, page/source metadata, table identity, guideline version, and current-version flags.
- The system must store parent chunks for full legal context and child chunks for precise retrieval.
- The system must tag embeddings with model and version metadata.

### Retrieval

- The system must support hybrid vector and full-text retrieval.
- The system must filter by agency and current-version status.
- The system must support optional section-scoped search.
- The system must return parent context alongside child matches.
- The system must expose reranker metadata when reranking is used.

### Semantic Intent Search

- The system must use semantic embeddings compatible between ingestion and query time.
- The system must rerank candidate chunks using a BGE cross-encoder sidecar.
- The system must retrieve relevant sections even when user wording differs from formal guideline wording.
- The system must maintain an evaluation gold set for known semantic-intent examples.

### Grounded Answer Generation

- The system must answer only from retrieved source blocks.
- The system must return structured JSON responses.
- The system must include citations for supported answers.
- The system must reject unsupported, weakly cited, malformed, or out-of-scope model outputs.
- The system must return a controlled compliance error when it cannot safely answer.

### DU XML Document Checklist

- The system must accept a DU XML file using multipart form upload.
- The system must parse MISMO/DU XML securely and namespace-aware.
- The system must reject blank, malformed, oversized, or unsafe XML.
- The system must normalize loan purpose, refinance type, mortgage type, occupancy, construction method, unit count, income types, asset types, liabilities, and DU extension indicators.
- The system must create deterministic document triggers from the normalized profile.
- The system must retrieve guideline evidence per trigger.
- The system must generate checklist items only from retrieved evidence.
- The system must include document name, category, required reason, triggering XML facts, confidence, citations, and document age fields.
- The system must set unsupported age/lookback/freshness values to `unknown`.
- The system must persist checklist audit records.

## Non-Functional Requirements

### Compliance And Auditability

- Every answer and checklist item must be traceable to selected guideline context.
- Audit records must include user query or synthetic workflow query, retrieved child IDs, selected parent IDs, diagnostics, response JSON, and model metadata.
- Guideline versions must be preserved for current and future historical replay.

### Security

- Runtime must support local/on-premises or air-gapped deployment.
- XML parsing must disable DTDs and external entities.
- The system must not expose raw unvalidated model output.
- Future production rollout should add authentication, authorization, and role-based access to audit logs.

### Reliability

- Reranking failures or timeouts should fall back safely where supported.
- Generation failures must return controlled responses rather than partial or unvalidated output.
- Checklist generation must drop unsupported checklist items rather than return uncited requirements.

### Performance

- Retrieval should use indexed PostgreSQL vector and full-text search.
- Reranking should operate on a bounded candidate pool.
- Ollama generation should use deterministic low-temperature settings.
- Latency should be tracked for retrieval, reranking, generation, validation, and audit writes.
- DU XML checklist generation must use checklist-specific performance controls instead of the full interactive query retrieval settings.
- Checklist trigger retrieval should run with bounded parallelism to reduce wall-clock time while avoiding unbounded sidecar load.
- Checklist prompts should cap evidence volume so generation remains practical for processor-facing workflows.

### DU Checklist Performance Decisions

The DU XML checklist workflow originally ran each document trigger sequentially through the full RAG retrieval and reranking path. For sample purchase XMLs, this caused response times close to five minutes and made client timeouts likely.

The current design keeps the checklist synchronous for the current platform scope but applies these performance decisions:

- Use smaller checklist-specific retrieval pools: 20 retrieval candidates and 10 reranker candidates per trigger.
- Run up to three trigger retrievals in parallel.
- Group duplicate income triggers, such as overtime and bonus, into the main qualifying-income retrieval when possible.
- Cap merged checklist evidence to 10 chunks.
- Limit source context sent to the checklist prompt to 1,200 characters per evidence chunk.
- Keep the standard `/api/rag/query` retrieval settings unchanged so answer quality for direct guideline questions is not affected by checklist tuning.

The measured C01 checklist smoke test improved from timeout-prone roughly five-minute behavior to about 109 seconds with `topK=3`, returning a successful checklist response.

## Business Rules

- Gemma/Ollama must not be used as the retrieval engine.
- The LLM must not parse DU XML. XML parsing is deterministic Java code.
- Checklist output is guideline-derived and must always include a warning about official DU Findings and overlays.
- Age/lookback requirements must be grounded in cited guideline text or returned as `unknown`.
- Unsupported scenarios must return a controlled compliance error or omit unsupported checklist items.
- Current guidelines are used by default unless historical retrieval is explicitly requested in a future phase.

## Acceptance Criteria

- `POST /api/rag/retrieve` returns relevant child chunks, parent context, section IDs, scores, and metadata.
- `POST /api/rag/query` returns citation-locked answers for supported questions.
- Unsupported questions return the exact compliance fallback instead of invented rules.
- Semantic intent queries such as `IRS Form 4506-C age limit` retrieve section `B3-2-02`.
- Audit records are written for successful and controlled-failure query flows.
- `POST /api/rag/document-checklist` accepts DU XML upload.
- DU XML parser extracts loan profiles from sample DU XML files.
- Checklist responses include cited required documents, triggering XML facts, confidence, warnings, and grounded or `unknown` age fields.
- Checklist audits capture parsed profile, triggers, retrieved evidence, selected parent IDs, model metadata, and final response.
- Documentation exists for endpoint usage, limitations, setup, testing, and troubleshooting.

## Current Platform Scope

Implemented platform scope includes:

- Fannie Mae Selling Guide ingestion.
- PostgreSQL/pgvector parent-child chunk store.
- Semantic query embeddings using `BAAI/bge-m3`.
- Hybrid vector and full-text retrieval.
- BGE reranker sidecar.
- Grounded answer endpoint with citation validation.
- Audit diagnostics for retrieval, reranking, and generation.
- DU XML document checklist endpoint.
- Documentation and sample curl requests.

Remaining production hardening includes:

- Authentication and authorization.
- Multi-agency ingestion for Freddie Mac, FHA, VA, and overlays.
- Dedicated historical/as-of-date query UX.
- Production observability dashboards.
- Full air-gapped installation bundle.
- Business validation of generated checklist output against official underwriting process.

