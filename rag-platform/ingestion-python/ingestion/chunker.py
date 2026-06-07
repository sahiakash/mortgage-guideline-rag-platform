from __future__ import annotations

import re
from dataclasses import dataclass
from datetime import date

from ingestion.embeddings import EmbeddingProvider
from ingestion.models import ChildChunk, ParentChunk, ParsedDocument


SECTION_RE = re.compile(r"\b([A-Z]\d+-\d+(?:\.\d+)?-\d{2})\b")
TABLE_LINE_RE = re.compile(r"(\s{2,}.+\s{2,}.+)|(\|.+\|)")
EFFECTIVE_DATE_RE = re.compile(r"(?i)(?:effective|updated|published)?\s*(\d{2})/(\d{2})/(\d{4})")


@dataclass(frozen=True)
class ChunkingConfig:
    child_min_tokens: int = 30
    child_max_tokens: int = 350
    parent_max_tokens: int = 1800


def build_chunks(
    parsed: ParsedDocument,
    embedding_provider: EmbeddingProvider,
    config: ChunkingConfig | None = None,
) -> tuple[list[ParentChunk], list[ChildChunk]]:
    config = config or ChunkingConfig()
    parents = _build_parent_chunks(parsed, config)
    children = _build_child_chunks(parsed, parents, embedding_provider, config)
    return parents, children


def _build_parent_chunks(parsed: ParsedDocument, config: ChunkingConfig) -> list[ParentChunk]:
    parents: list[ParentChunk] = []
    active_lines: list[str] = []
    active_section: str | None = None
    active_heading: str | None = None
    start_page = 1

    def flush(end_page: int) -> None:
        nonlocal active_lines, active_section, active_heading, start_page
        text = "\n".join(active_lines).strip()
        if not text:
            return
        table_ids = _table_ids(active_section, text)
        parents.append(
            ParentChunk(
                chunk_id=f"parent-{len(parents) + 1}",
                document_name=parsed.metadata.document_name,
                agency=parsed.metadata.agency,
                guideline_version=parsed.metadata.guideline_version,
                effective_date=_extract_effective_date(text),
                valid_from=parsed.metadata.published_date,
                valid_to=None,
                is_current=True,
                document_revision_hash=parsed.metadata.document_revision_hash,
                section_id=active_section,
                heading=active_heading,
                start_page=start_page,
                end_page=end_page,
                full_text=text,
                table_ids=table_ids,
            )
        )
        active_lines = []

    for page in parsed.pages:
        for raw_line in page.text.splitlines():
            line = _normalize_line(raw_line)
            if not line:
                continue

            section_match = SECTION_RE.search(line)
            is_new_section = bool(section_match and section_match.group(1) != active_section)
            exceeds_parent_size = len(" ".join(active_lines).split()) >= config.parent_max_tokens

            if active_lines and (is_new_section or exceeds_parent_size):
                flush(page.page_number)
                start_page = page.page_number

            if is_new_section:
                active_section = section_match.group(1)
                active_heading = line
                start_page = page.page_number

            active_lines.append(line)

    flush(parsed.metadata.page_count)
    return parents


def _build_child_chunks(
    parsed: ParsedDocument,
    parents: list[ParentChunk],
    embedding_provider: EmbeddingProvider,
    config: ChunkingConfig,
) -> list[ChildChunk]:
    children: list[ChildChunk] = []
    for parent in parents:
        table_id = parent.table_ids[0] if parent.table_ids else None
        child_texts = [parent.full_text] if table_id else _split_text(parent.full_text, config)
        for text in child_texts:
            normalized = text.strip()
            if not normalized:
                continue
            if not table_id and len(normalized.split()) < config.child_min_tokens:
                continue
            children.append(
                ChildChunk(
                    chunk_id=f"child-{len(children) + 1}",
                    parent_id=parent.chunk_id,
                    child_text=normalized,
                    agency=parsed.metadata.agency,
                    section_id=parent.section_id,
                    guideline_version=parsed.metadata.guideline_version,
                    effective_date=parent.effective_date,
                    valid_from=parent.valid_from,
                    valid_to=None,
                    is_current=True,
                    table_id=table_id,
                    document_revision_hash=parsed.metadata.document_revision_hash,
                    embedding_model=embedding_provider.model_name,
                    embedding_version=embedding_provider.model_version,
                    embedding=embedding_provider.embed(normalized),
                )
            )
    return children


def _split_text(text: str, config: ChunkingConfig) -> list[str]:
    paragraphs = [paragraph.strip() for paragraph in re.split(r"\n{2,}", text) if paragraph.strip()]
    chunks: list[str] = []
    active: list[str] = []
    active_tokens = 0

    for paragraph in paragraphs:
        token_count = len(paragraph.split())
        if token_count > config.child_max_tokens:
            if active:
                chunks.append("\n\n".join(active))
                active = []
                active_tokens = 0
            chunks.extend(_split_long_text(paragraph, config.child_min_tokens, config.child_max_tokens))
            continue
        if active and active_tokens + token_count > config.child_max_tokens:
            chunks.append("\n\n".join(active))
            active = []
            active_tokens = 0
        active.append(paragraph)
        active_tokens += token_count

    if active:
        chunks.append("\n\n".join(active))

    return _merge_small_chunks(chunks, config.child_min_tokens, config.child_max_tokens)


def _split_long_text(text: str, min_tokens: int, max_tokens: int) -> list[str]:
    words = text.split()
    chunks = [" ".join(words[index : index + max_tokens]) for index in range(0, len(words), max_tokens)]
    if len(chunks) > 1 and len(chunks[-1].split()) < min_tokens:
        combined = f"{chunks[-2]} {chunks[-1]}".split()
        midpoint = len(combined) // 2
        chunks[-2] = " ".join(combined[:midpoint])
        chunks[-1] = " ".join(combined[midpoint:])
    return chunks


def _merge_small_chunks(chunks: list[str], min_tokens: int, max_tokens: int) -> list[str]:
    merged: list[str] = []
    for chunk in chunks:
        if merged and len(chunk.split()) < min_tokens:
            candidate = f"{merged[-1]}\n\n{chunk}"
            if len(candidate.split()) <= max_tokens:
                merged[-1] = candidate
                continue
        merged.append(chunk)
    return merged


def _table_ids(section_id: str | None, text: str) -> list[str]:
    lines = text.splitlines()
    table_line_count = sum(1 for line in lines if TABLE_LINE_RE.search(line))
    if table_line_count < 3:
        return []
    prefix = section_id or "unknown-section"
    return [f"{prefix}-table-1"]


def _extract_effective_date(text: str) -> date | None:
    match = EFFECTIVE_DATE_RE.search(text)
    if not match:
        return None
    month, day, year = (int(part) for part in match.groups())
    return date(year, month, day)


def _normalize_line(line: str) -> str:
    return re.sub(r"\s+", " ", line).strip()
