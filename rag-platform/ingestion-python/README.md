# RAG Ingestion

Milestone 2 offline ingestion pipeline for the Fannie Mae Selling Guide.

## Validate Before Ingest

```bash
python -m ingestion.validate \
  --pdf ../../Selling-Guide_05-06-26_highlighted_FINAL.pdf \
  --agency Fannie_Mae \
  --version 2026-05-06 \
  --fail-fast
```

## Ingest Into Postgres

```bash
python -m ingestion.ingest \
  --document ../../Selling-Guide_05-06-26_highlighted_FINAL.pdf \
  --agency Fannie_Mae \
  --version 2026-05-06 \
  --database-url postgresql://postgres:postgres@localhost:5432/postgres
```

The default embedding implementation is deterministic and local so validation can run without downloading model artifacts. Replace it with a model-backed provider once the offline `bge-m3` artifact is staged.
