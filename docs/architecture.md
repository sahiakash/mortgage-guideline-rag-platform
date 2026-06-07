# Architecture

## Overview

This project uses a Java-first RAG architecture with Python sidecars for AI-heavy document and reranking tasks.

```mermaid
flowchart LR
    pdf["Guideline PDF"] --> ingestion["Python Ingestion"]
    ingestion --> db["PostgreSQL + pgvector"]
    user["User / API Client"] --> spring["Spring Boot API"]
    spring --> retrieval["Hybrid Retrieval"]
    retrieval --> db
    retrieval --> reranker["Python BGE Reranker"]
    reranker --> prompt["Prompt Builder"]
    prompt --> ollama["Ollama / Gemma"]
    ollama --> validator["JSON + Citation Validator"]
    validator --> audit["PostgreSQL Audit Log"]
    validator --> response["API Response"]
```

## Service Responsibilities

| Service | Responsibility |
|---|---|
| `rag-backend` | API, retrieval orchestration, prompt construction, validation, audit |
| `rag-reranker` | Query embeddings and cross-encoder reranking |
| `postgres` | Chunks, embeddings, metadata, and audit log |
| Host Ollama | Local grounded answer generation |
| `rag-ingestion` | Optional batch ingestion of guideline PDFs |

## Design Principles

- Keep the API and audit flow in Java/Spring Boot.
- Use Python only where the AI/document ecosystem is stronger.
- Use Gemma only after retrieval and reranking.
- Require citation locking before returning generated content.
- Preserve guideline section IDs and versions for traceability.
- Keep DU XML parsing deterministic and separate from LLM generation.

