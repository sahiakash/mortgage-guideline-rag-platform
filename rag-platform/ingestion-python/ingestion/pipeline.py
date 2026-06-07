from __future__ import annotations

from datetime import date
from pathlib import Path

from ingestion.chunker import build_chunks
from ingestion.embeddings import build_embedding_provider
from ingestion.models import IngestionResult
from ingestion.pdf_parser import parse_pdf


def build_ingestion_result(
    pdf_path: Path,
    agency: str,
    guideline_version: str,
    published_date: date,
    embedding_dimension: int = 1024,
    embedding_provider_name: str = "deterministic",
    embedding_model: str = "BAAI/bge-m3",
) -> IngestionResult:
    parsed = parse_pdf(
        pdf_path=pdf_path,
        agency=agency,
        guideline_version=guideline_version,
        published_date=published_date,
    )
    embedding_provider = build_embedding_provider(
        provider=embedding_provider_name,
        model_name=embedding_model,
        dimension=embedding_dimension,
    )
    parents, children = build_chunks(parsed, embedding_provider)
    return IngestionResult(metadata=parsed.metadata, parents=parents, children=children)
