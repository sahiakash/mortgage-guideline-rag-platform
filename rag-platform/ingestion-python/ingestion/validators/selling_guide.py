from __future__ import annotations

from dataclasses import dataclass
from datetime import date

from ingestion.models import ChildChunk, IngestionResult, ParentChunk


@dataclass(frozen=True)
class ValidationIssue:
    code: str
    message: str


@dataclass(frozen=True)
class ValidationReport:
    issues: list[ValidationIssue]

    @property
    def ok(self) -> bool:
        return not self.issues


def validate_ingestion_result(
    result: IngestionResult,
    expected_agency: str,
    expected_published_date: date,
    expected_embedding_dimension: int = 1024,
    require_smoke_sections: bool = True,
) -> ValidationReport:
    issues: list[ValidationIssue] = []
    issues.extend(_validate_document_metadata(result, expected_agency, expected_published_date))
    issues.extend(_validate_section_ids(result.children))
    issues.extend(_validate_table_preservation(result.parents, result.children))
    issues.extend(_validate_parent_child_integrity(result.parents, result.children))
    issues.extend(_validate_chunk_sizes(result.children))
    issues.extend(_validate_version_flags(result.parents, result.children))
    issues.extend(_validate_embeddings(result.children, expected_embedding_dimension))
    issues.extend(_validate_chunk_quality(result.parents, result.children))
    if require_smoke_sections:
        issues.extend(_validate_smoke_sections(result.parents, result.children))
    return ValidationReport(issues=issues)


def _validate_document_metadata(
    result: IngestionResult,
    expected_agency: str,
    expected_published_date: date,
) -> list[ValidationIssue]:
    metadata = result.metadata
    issues: list[ValidationIssue] = []
    if metadata.agency != expected_agency:
        issues.append(ValidationIssue("metadata.agency", f"Expected agency {expected_agency}, got {metadata.agency}"))
    if metadata.published_date != expected_published_date:
        issues.append(
            ValidationIssue(
                "metadata.published_date",
                f"Expected published date {expected_published_date}, got {metadata.published_date}",
            )
        )
    if metadata.page_count < 1000:
        issues.append(ValidationIssue("metadata.page_count", f"Expected at least 1000 pages, got {metadata.page_count}"))
    if len(metadata.document_revision_hash) != 64:
        issues.append(ValidationIssue("metadata.revision_hash", "Expected SHA-256 document revision hash"))
    return issues


def _validate_section_ids(children: list[ChildChunk]) -> list[ValidationIssue]:
    if not children:
        return [ValidationIssue("sections.empty", "No child chunks were produced")]
    missing = sum(1 for child in children if not child.section_id)
    missing_ratio = missing / len(children)
    if missing_ratio > 0.10:
        return [
            ValidationIssue(
                "sections.missing_ratio",
                f"Too many child chunks missing section_id: {missing_ratio:.1%}",
            )
        ]
    return []


def _validate_table_preservation(
    parents: list[ParentChunk],
    children: list[ChildChunk],
) -> list[ValidationIssue]:
    issues: list[ValidationIssue] = []
    parent_by_id = {parent.chunk_id: parent for parent in parents}
    table_children = [child for child in children if child.table_id]
    for child in table_children:
        parent = parent_by_id.get(child.parent_id)
        if not parent:
            continue
        if child.table_id not in parent.table_ids:
            issues.append(ValidationIssue("tables.parent_link", f"Table child {child.chunk_id} missing parent table_id"))
        if "|" not in child.child_text and _line_table_count(child.child_text) < 3:
            issues.append(ValidationIssue("tables.markdown", f"Table child {child.chunk_id} does not contain table-like text"))
    return issues


def _validate_parent_child_integrity(
    parents: list[ParentChunk],
    children: list[ChildChunk],
) -> list[ValidationIssue]:
    parent_ids = {parent.chunk_id for parent in parents}
    issues: list[ValidationIssue] = []
    for child in children:
        if child.parent_id not in parent_ids:
            issues.append(ValidationIssue("parent_child.missing_parent", f"Child {child.chunk_id} has invalid parent_id"))
    return issues


def _validate_chunk_sizes(children: list[ChildChunk]) -> list[ValidationIssue]:
    issues: list[ValidationIssue] = []
    for child in children:
        token_count = len(child.child_text.split())
        if child.table_id:
            continue
        if token_count < 30 or token_count > 350:
            issues.append(
                ValidationIssue(
                    "chunk_size.bounds",
                    f"Child {child.chunk_id} has {token_count} tokens outside 30-350",
                )
            )
    return issues[:25]


def _validate_version_flags(
    parents: list[ParentChunk],
    children: list[ChildChunk],
) -> list[ValidationIssue]:
    issues: list[ValidationIssue] = []
    for item in [*parents, *children]:
        if item.valid_to is not None:
            issues.append(ValidationIssue("version.valid_to", f"{item.chunk_id} should be current with valid_to=None"))
        if item.is_current is not True:
            issues.append(ValidationIssue("version.is_current", f"{item.chunk_id} should have is_current=True"))
    return issues


def _validate_embeddings(
    children: list[ChildChunk],
    expected_embedding_dimension: int,
) -> list[ValidationIssue]:
    issues: list[ValidationIssue] = []
    for child in children:
        if len(child.embedding) != expected_embedding_dimension:
            issues.append(
                ValidationIssue(
                    "embeddings.dimension",
                    f"Child {child.chunk_id} embedding dimension {len(child.embedding)} != {expected_embedding_dimension}",
                )
            )
    return issues[:25]


def _validate_chunk_quality(
    parents: list[ParentChunk],
    children: list[ChildChunk],
) -> list[ValidationIssue]:
    issues: list[ValidationIssue] = []
    if not parents:
        issues.append(ValidationIssue("quality.no_parents", "No parent chunks were produced"))
    if not children:
        issues.append(ValidationIssue("quality.no_children", "No child chunks were produced"))
    empty_children = [child.chunk_id for child in children if not child.child_text.strip()]
    if empty_children:
        issues.append(ValidationIssue("quality.empty_children", f"Empty child chunks: {empty_children[:5]}"))
    duplicate_count = len(children) - len({child.child_text for child in children})
    if duplicate_count:
        issues.append(ValidationIssue("quality.duplicate_children", f"Duplicate child text chunks: {duplicate_count}"))
    return issues


def _validate_smoke_sections(
    parents: list[ParentChunk],
    children: list[ChildChunk],
) -> list[ValidationIssue]:
    required_sections = {"B2-1.1-01", "B2-1.2-01", "A2-4.1-03", "B3-3.1-01"}
    parent_sections = {parent.section_id for parent in parents}
    child_sections = {child.section_id for child in children}
    missing = sorted(section for section in required_sections if section not in parent_sections and section not in child_sections)
    if missing:
        return [ValidationIssue("smoke.sections", f"Missing Selling Guide smoke sections: {', '.join(missing)}")]
    return []


def _line_table_count(text: str) -> int:
    return sum(1 for line in text.splitlines() if len(line.split()) >= 4 and "  " in line)
