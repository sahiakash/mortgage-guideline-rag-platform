from __future__ import annotations

from dataclasses import dataclass, field
from datetime import date


@dataclass(frozen=True)
class DocumentMetadata:
    document_name: str
    agency: str
    guideline_version: str
    published_date: date
    page_count: int
    document_revision_hash: str
    source_path: str


@dataclass(frozen=True)
class ParsedPage:
    page_number: int
    text: str


@dataclass(frozen=True)
class ParsedDocument:
    metadata: DocumentMetadata
    pages: list[ParsedPage]

    @property
    def text(self) -> str:
        return "\n\n".join(page.text for page in self.pages if page.text.strip())


@dataclass
class ParentChunk:
    chunk_id: str
    document_name: str
    agency: str
    guideline_version: str
    effective_date: date | None
    valid_from: date | None
    valid_to: date | None
    is_current: bool
    document_revision_hash: str
    section_id: str | None
    heading: str | None
    start_page: int
    end_page: int
    full_text: str
    table_ids: list[str] = field(default_factory=list)


@dataclass
class ChildChunk:
    chunk_id: str
    parent_id: str
    child_text: str
    agency: str
    section_id: str | None
    guideline_version: str
    effective_date: date | None
    valid_from: date | None
    valid_to: date | None
    is_current: bool
    table_id: str | None
    document_revision_hash: str
    embedding_model: str
    embedding_version: str
    embedding: list[float]


@dataclass(frozen=True)
class IngestionResult:
    metadata: DocumentMetadata
    parents: list[ParentChunk]
    children: list[ChildChunk]
