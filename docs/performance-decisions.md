# Performance Decisions

## Problem

The DU XML document checklist endpoint originally ran every document trigger through the full retrieval/reranking path sequentially. For purchase samples with multiple income and asset facts, this created several expensive BGE reranker calls before a large Ollama prompt.

Observed behavior before tuning: roughly five minutes and timeout-prone for `DI-C01_DU Spec 1.9.1_Fixed Primary Attchd.xml`.

## Decisions Implemented

| Decision | Reason |
|---|---|
| Checklist-specific retrieval tuning | Avoid changing high-recall defaults for `/api/rag/query` |
| Retrieval candidate pool `20` | Reduce database and reranker workload per trigger |
| Reranker candidate pool `10` | BGE reranking dominates latency |
| Max parallel trigger retrievals `3` | Reduce wall-clock time without overloading the sidecar |
| Max evidence chunks `10` | Keep prompt size bounded |
| Context per evidence chunk `1200` chars | Reduce Ollama generation latency |
| Group overtime/bonus income triggers | Avoid duplicate income retrieval passes |

## Current Runtime Knobs

```env
RAG_CHECKLIST_RETRIEVAL_CANDIDATE_POOL_SIZE=20
RAG_CHECKLIST_RERANKER_CANDIDATE_POOL_SIZE=10
RAG_CHECKLIST_MAX_PARALLEL_RETRIEVALS=3
RAG_CHECKLIST_MAX_EVIDENCE_CHUNKS=10
RAG_CHECKLIST_CONTEXT_CHARACTERS_PER_CHUNK=1200
```

## Result

Measured C01 checklist smoke test after optimization:

- Request: `topK=3`
- Status: `HTTP 200`
- Checklist items: `4`
- Time: about `109s`

## Future Options

- Add response caching for repeated sample XMLs or unchanged loan profiles.
- Add async job mode for production API gateways.
- Add specialized deterministic checklist templates for common document classes.
- Add section hints per trigger to reduce retrieval search space further.

