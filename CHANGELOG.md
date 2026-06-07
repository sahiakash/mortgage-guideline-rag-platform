# Changelog

## 0.7.0 - Documentation Restructure

- Moved business and technical design docs into `docs/`.
- Archived early planning documents under `docs/internal/`.
- Added documentation index and internal archive README.
- Updated root and platform README links.

## 0.6.0 - DU XML Checklist Performance

- Added checklist-specific retrieval and reranker candidate pools.
- Added bounded parallel trigger retrieval.
- Grouped common income triggers to reduce duplicate retrieval calls.
- Capped checklist evidence chunks and prompt context size.
- Improved C01 checklist smoke latency from timeout-prone roughly five-minute behavior to about 109 seconds with `topK=3`.

## 0.5.0 - DU XML Document Checklist

- Added `POST /api/rag/document-checklist`.
- Added secure namespace-aware DU XML parser.
- Added loan profile normalization and deterministic document triggers.
- Added checklist prompt, validator, citation locking, and audit persistence.
- Added parser, trigger, validator, and service tests.

## 0.4.0 - Grounded RAG Answers

- Added `POST /api/rag/query`.
- Integrated Ollama/Gemma generation.
- Added JSON response validation, citation locking, and controlled compliance fallback.
- Added audit diagnostics for retrieval and generation.

## 0.3.0 - Semantic Intent Search

- Replaced placeholder embeddings with local semantic embeddings.
- Enabled BGE reranker sidecar.
- Added retrieval gold-set evaluation for semantic queries.
- Tuned retrieval/reranker candidate depth.

## 0.2.0 - Hybrid Retrieval

- Added `POST /api/rag/retrieve`.
- Implemented PostgreSQL vector and full-text retrieval.
- Added parent context expansion and version-aware filters.

## 0.1.0 - Platform Foundation

- Added Spring Boot backend shell.
- Added PostgreSQL/pgvector schema.
- Added Python ingestion and reranker project structure.
- Added Docker build files for backend, ingestion, and reranker services.

