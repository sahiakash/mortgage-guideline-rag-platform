> Archived internal planning document. For the current public-facing design, see [../technical-design.md](../technical-design.md).

---
name: Intent Search Implementation
overview: Implement real intent-based search by replacing placeholder embeddings and reranking with semantic models, tuning retrieval depth, and creating evaluation gates. Domain query expansion and multi-query variants are deferred to a later intent-search phase.
todos:
  - id: baseline-eval
    content: Create retrieval gold-set evaluation for intent-search examples and baseline current recall/MRR
    status: completed
  - id: retrieval-depth
    content: Increase retrieval candidate pool and tune hybrid fusion without query expansion
    status: completed
  - id: semantic-embeddings
    content: Introduce real local embedding provider and re-ingest/backfill chunk vectors
    status: completed
  - id: bge-reranker
    content: Enable BGE cross-encoder reranker in the Python sidecar and Compose config
    status: completed
  - id: diagnostics
    content: Add retrieval/generation diagnostics to audit/logs for easier failure analysis
    status: pending
  - id: acceptance-tests
    content: Add acceptance tests for IRS 4506-C, seller obligations, limited cash-out, and LTV examples
    status: completed
isProject: false
---

# Real Intent-Based Search Plan

## Goal
Make queries like `IRS Form 4506-C age limit` retrieve the same guideline evidence as guide-aligned wording like `validity period after borrower signs it`, without requiring users to know exact Fannie Mae terminology.

Primary mechanism for this phase: **semantic embeddings + cross-encoder reranking + deeper candidate retrieval**, not hand-authored synonym expansion.

Current limitation:

```17:31:/Users/akashsahi/TouchlessAutomation/MyPocDocuments/RAG/FanniMaeRAG/rag-platform/backend-java/src/main/java/com/touchlessautomation/rag/retrieval/QueryEmbeddingService.java
    double[] embed(String text) {
        double[] vector = new double[DIMENSION];
        // ... token hashing, not semantic embeddings
        byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
```

```30:47:/Users/akashsahi/TouchlessAutomation/MyPocDocuments/RAG/FanniMaeRAG/rag-platform/reranker-python/app/providers.py
class PlaceholderRerankerProvider(RerankerProvider):
    """Deterministic lexical overlap reranker for local tests and CI."""
    // ...
    overlap = len(query_tokens & _tokenize(candidate.text))
```

## Out of Scope (Later Intent-Search Phase)

Deferred intentionally so multiple intent-search approaches can be evaluated later without locking in one synonym strategy:

- **Domain intent expansion** (e.g. `age limit` -> `validity period`, mortgage glossary)
- **Multi-query retrieval** over expanded query variants
- **LLM-based query rewriting** before retrieval

These remain valid follow-ons after semantic embeddings and BGE reranking are in place and measured.

## Target Flow

```mermaid
flowchart TD
    userQuery[User Query] --> vectorSearch[Semantic Vector Search]
    userQuery --> textSearch[Full Text Search]
    vectorSearch --> mergeCandidates[Merge And Fuse Candidates]
    textSearch --> mergeCandidates
    mergeCandidates --> bgeReranker[BGE Cross Encoder Reranker]
    bgeReranker --> parentContext[Parent Context Expansion]
    parentContext --> answerGeneration[Grounded Answer Generation]
    answerGeneration --> citationValidation[Citation Validation]
```

## Phase 1: Retrieval Evaluation Baseline
Create a small gold-set evaluation harness before changing behavior.

Add representative questions and expected sections, starting with:

- `IRS Form 4506-C age limit` -> `B3-2-02`
- `How long is IRS Form 4506-C valid after signing?` -> `B3-2-02`
- `seller contractual obligations` -> `A2-1-01`
- `limited cash-out refinance requirements` -> relevant limited cash-out refinance sections

Deliverables:

- Add retrieval gold-set data under `/Users/akashsahi/TouchlessAutomation/MyPocDocuments/RAG/FanniMaeRAG/rag-platform/eval/`.
- Add a script/test that calls `/api/rag/retrieve` or repository-level retrieval and reports recall@k, MRR, and expected-section hit rate.
- Capture current baseline scores with the placeholder implementation.

## Phase 2: Retrieval Candidate Depth And Fusion
Improve recall before reranking without query expansion.

Implementation shape:

- Increase internal candidate pool independently from final `topK` (e.g. fetch 30–50 candidates, rerank down to `topK`).
- Review vector/text fusion weights in `RetrievalService` after real embeddings are available.
- Optionally expose `candidatePoolSize` via config separate from `topK`.

Key current code to evolve:

```41:53:/Users/akashsahi/TouchlessAutomation/MyPocDocuments/RAG/FanniMaeRAG/rag-platform/backend-java/src/main/java/com/touchlessautomation/rag/retrieval/RetrievalService.java
        NormalizedRetrievalRequest normalized = request.normalized();
        int candidateLimit = Math.max(normalized.topK(), normalized.topK() * CANDIDATE_MULTIPLIER);
        String queryEmbedding = queryEmbeddingService.toVectorLiteral(
                queryEmbeddingService.embed(normalized.query())
        );

        List<RetrievalCandidate> vectorCandidates = retrievalRepository.vectorSearch(
```

## Phase 3: Real Semantic Embeddings
Replace deterministic hash embeddings with a real local embedding model.

Recommended default:

- Use a Python embedding sidecar with `BAAI/bge-m3` or `nomic-embed-text`.
- Keep Java as the production API, but call the embedding sidecar for query embeddings.
- Use the same provider during ingestion so stored chunk embeddings and query embeddings are compatible.

Files to update:

- `/Users/akashsahi/TouchlessAutomation/MyPocDocuments/RAG/FanniMaeRAG/rag-platform/ingestion-python/ingestion/embeddings.py`
- `/Users/akashsahi/TouchlessAutomation/MyPocDocuments/RAG/FanniMaeRAG/rag-platform/backend-java/src/main/java/com/touchlessautomation/rag/retrieval/QueryEmbeddingService.java`
- `/Users/akashsahi/TouchlessAutomation/Infrastructure/docker-compose.yml`

Important migration point:

- Existing rows use `deterministic-hash-embedding`; after introducing real embeddings, re-ingest the Selling Guide or backfill `mortgage_child_chunks.embedding` with the new model.
- Record `embedding_model` and `embedding_version` so retrieval can reject mismatched models if needed.

## Phase 4: Enable Real BGE Reranker
Switch reranking from placeholder overlap to the existing `BgeRerankerProvider`.

Current Compose setting:

```150:152:/Users/akashsahi/TouchlessAutomation/Infrastructure/docker-compose.yml
    environment:
      RERANKER_PROVIDER: placeholder
      RERANKER_MODEL: BAAI/bge-reranker-base
```

Plan:

- Package `sentence-transformers` dependencies and model artifacts in the reranker image or mounted local model directory.
- Set `RERANKER_PROVIDER=bge`.
- Increase `RERANKER_TIMEOUT_MS` if needed.
- Keep fallback behavior if the reranker times out or fails.

## Phase 5: Better Diagnostics And Audit Metadata
Make failures easier to diagnose.

Add internal metadata for:

- original query
- retrieval candidate count
- embedding model/version
- reranker provider/model
- generation failure reason, such as `MODEL_MISSING_CITATIONS` or `CITATION_NOT_IN_CONTEXT`

This avoids confusing cases where content was retrieved but the user only sees the generic compliance fallback.

## Phase 6: Acceptance Tests
Use the gold set to validate before and after each phase.

Acceptance criteria:

- `IRS Form 4506-C age limit` retrieves `B3-2-02` in top 2 (semantic + BGE; no synonym expansion required).
- `IRS Form 4506-C age limit` returns the 120-day answer with a citation when generation succeeds.
- Broad queries do not regress existing tests for limited cash-out refinance and principal residence LTV.
- Retrieval recall@5 improves over the current baseline.
- Reranker metadata shows `provider=bge` when the real model is enabled.
- Compliance fallback still occurs for truly unsupported questions.

## Recommended Implementation Order

1. Add retrieval eval gold set.
2. Replace deterministic embeddings with real embedding sidecar.
3. Re-ingest or backfill vectors.
4. Enable BGE reranker.
5. Tune candidate pool size and fusion weights.
6. Add audit diagnostics and update README runbook.
7. Run acceptance tests against gold set.

Later (separate intent-search initiative): domain expansion, multi-query variants, and/or LLM query rewriting—compare approaches using the same gold set from Phase 1.
