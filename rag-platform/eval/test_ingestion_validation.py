from __future__ import annotations

import sys
from datetime import date
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "ingestion-python"))

from ingestion.embeddings import DeterministicEmbeddingProvider
from ingestion.models import ChildChunk, DocumentMetadata, IngestionResult, ParentChunk
from ingestion.validators import validate_ingestion_result


def test_selling_guide_validation_accepts_valid_result() -> None:
    result = _valid_result()

    report = validate_ingestion_result(
        result,
        expected_agency="Fannie_Mae",
        expected_published_date=date(2026, 5, 6),
    )

    assert report.ok, [issue.message for issue in report.issues]


def test_selling_guide_validation_rejects_missing_embedding_dimension() -> None:
    result = _valid_result()
    result.children[0].embedding = [0.1, 0.2]

    report = validate_ingestion_result(
        result,
        expected_agency="Fannie_Mae",
        expected_published_date=date(2026, 5, 6),
    )

    assert not report.ok
    assert any(issue.code == "embeddings.dimension" for issue in report.issues)


def _valid_result() -> IngestionResult:
    metadata = DocumentMetadata(
        document_name="Selling-Guide_05-06-26_highlighted_FINAL.pdf",
        agency="Fannie_Mae",
        guideline_version="2026-05-06",
        published_date=date(2026, 5, 6),
        page_count=1189,
        document_revision_hash="a" * 64,
        source_path="/tmp/Selling-Guide_05-06-26_highlighted_FINAL.pdf",
    )
    embedding_provider = DeterministicEmbeddingProvider()
    parents: list[ParentChunk] = []
    children: list[ChildChunk] = []
    sections = ["B2-1.1-01", "B2-1.2-01", "A2-4.1-03", "B3-3.1-01"]
    for index, section in enumerate(sections, start=1):
        is_table = section == "B2-1.2-01"
        table_ids = [f"{section}-table-1"] if is_table else []
        text = _table_text(section) if is_table else _narrative_text(section)
        parent = ParentChunk(
            chunk_id=f"parent-{index}",
            document_name=metadata.document_name,
            agency=metadata.agency,
            guideline_version=metadata.guideline_version,
            effective_date=date(2026, 5, 6) if section == "A2-4.1-03" else None,
            valid_from=metadata.published_date,
            valid_to=None,
            is_current=True,
            document_revision_hash=metadata.document_revision_hash,
            section_id=section,
            heading=f"{section} Sample Heading",
            start_page=index,
            end_page=index,
            full_text=text,
            table_ids=table_ids,
        )
        parents.append(parent)
        children.append(
            ChildChunk(
                chunk_id=f"child-{index}",
                parent_id=parent.chunk_id,
                child_text=text,
                agency=metadata.agency,
                section_id=section,
                guideline_version=metadata.guideline_version,
                effective_date=parent.effective_date,
                valid_from=metadata.published_date,
                valid_to=None,
                is_current=True,
                table_id=table_ids[0] if table_ids else None,
                document_revision_hash=metadata.document_revision_hash,
                embedding_model=embedding_provider.model_name,
                embedding_version=embedding_provider.model_version,
                embedding=embedding_provider.embed(text),
            )
        )
    return IngestionResult(metadata=metadata, parents=parents, children=children)


def _narrative_text(section: str) -> str:
    return (
        f"{section} This sample subsection contains enough narrative text to satisfy the chunk "
        "validator boundaries while preserving the section identity and guideline metadata for "
        "the parent and child chunk relationship used by retrieval."
    )


def _table_text(section: str) -> str:
    return (
        f"{section} LTV Ratios\n"
        "| Occupancy | Units | Maximum LTV |\n"
        "| --- | --- | --- |\n"
        "| Principal Residence | 1 | 97% |\n"
        "| Second Home | 1 | 90% |\n"
    )
