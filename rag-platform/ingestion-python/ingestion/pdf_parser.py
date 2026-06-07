from __future__ import annotations

import hashlib
from datetime import date
from pathlib import Path

import fitz

from ingestion.models import DocumentMetadata, ParsedDocument, ParsedPage


def parse_pdf(
    pdf_path: Path,
    agency: str,
    guideline_version: str,
    published_date: date,
) -> ParsedDocument:
    pdf_path = pdf_path.expanduser().resolve()
    revision_hash = _sha256(pdf_path)

    with fitz.open(pdf_path) as pdf:
        pages = [
            ParsedPage(page_number=index + 1, text=_page_text_with_tables(page))
            for index, page in enumerate(pdf)
        ]
        page_count = pdf.page_count

    metadata = DocumentMetadata(
        document_name=pdf_path.name,
        agency=agency,
        guideline_version=guideline_version,
        published_date=published_date,
        page_count=page_count,
        document_revision_hash=revision_hash,
        source_path=str(pdf_path),
    )
    return ParsedDocument(metadata=metadata, pages=pages)


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as file:
        for block in iter(lambda: file.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def _page_text_with_tables(page: fitz.Page) -> str:
    text = page.get_text("text")
    tables = _extract_tables_markdown(page)
    if not tables:
        return text
    return text + "\n\n" + "\n\n".join(tables)


def _extract_tables_markdown(page: fitz.Page) -> list[str]:
    try:
        table_finder = page.find_tables()
    except Exception:
        return []

    markdown_tables: list[str] = []
    for table in getattr(table_finder, "tables", []):
        try:
            rows = table.extract()
        except Exception:
            continue
        markdown = _rows_to_markdown(rows)
        if markdown:
            markdown_tables.append(markdown)
    return markdown_tables


def _rows_to_markdown(rows: list[list[str | None]]) -> str | None:
    clean_rows = [
        [str(cell or "").replace("\n", " ").strip() for cell in row]
        for row in rows
        if row and any(str(cell or "").strip() for cell in row)
    ]
    if len(clean_rows) < 2:
        return None

    width = max(len(row) for row in clean_rows)
    padded_rows = [row + [""] * (width - len(row)) for row in clean_rows]
    header = padded_rows[0]
    separator = ["---"] * width
    body = padded_rows[1:]
    lines = [
        "| " + " | ".join(header) + " |",
        "| " + " | ".join(separator) + " |",
    ]
    lines.extend("| " + " | ".join(row) + " |" for row in body)
    return "\n".join(lines)
