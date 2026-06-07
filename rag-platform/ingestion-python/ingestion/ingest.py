from __future__ import annotations

import argparse
import sys
from datetime import date
from pathlib import Path

from ingestion.db import persist_ingestion_result
from ingestion.pipeline import build_ingestion_result
from ingestion.validators import validate_ingestion_result


def main() -> int:
    args = _parse_args()
    published_date = date.fromisoformat(args.version)
    result = build_ingestion_result(
        pdf_path=Path(args.document),
        agency=args.agency,
        guideline_version=args.version,
        published_date=published_date,
        embedding_dimension=args.embedding_dimension,
        embedding_provider_name=args.embedding_provider,
        embedding_model=args.embedding_model,
    )
    report = validate_ingestion_result(
        result,
        expected_agency=args.agency,
        expected_published_date=published_date,
        expected_embedding_dimension=args.embedding_dimension,
        require_smoke_sections=not args.skip_smoke_sections,
    )

    if not report.ok:
        print("Validation failed; refusing to write to PostgreSQL.")
        for issue in report.issues:
            print(f"- {issue.code}: {issue.message}")
        return 1

    if args.dry_run:
        print("Validation passed; dry run did not write to PostgreSQL.")
        print(f"Parent chunks: {len(result.parents)}")
        print(f"Child chunks: {len(result.children)}")
        return 0

    parent_count, child_count = persist_ingestion_result(
        database_url=args.database_url,
        result=result,
        replace_document=args.replace_document,
    )
    print(f"Inserted parent chunks: {parent_count}")
    print(f"Inserted child chunks: {child_count}")
    return 0


def _parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Validate and ingest a Selling Guide PDF into PostgreSQL.")
    parser.add_argument("--document", required=True, help="Path to the Selling Guide PDF.")
    parser.add_argument("--agency", default="Fannie_Mae", help="Agency metadata value.")
    parser.add_argument("--version", required=True, help="Guideline version/published date, YYYY-MM-DD.")
    parser.add_argument("--database-url", default="postgresql://postgres:postgres@localhost:5432/postgres")
    parser.add_argument("--embedding-dimension", type=int, default=1024)
    parser.add_argument(
        "--embedding-provider",
        choices=["deterministic", "sentence-transformers", "bge"],
        default="deterministic",
        help="Embedding provider used for chunk vectors.",
    )
    parser.add_argument("--embedding-model", default="BAAI/bge-m3", help="Sentence-transformers model name.")
    parser.add_argument("--replace-document", action="store_true", help="Delete prior rows for this document hash first.")
    parser.add_argument("--dry-run", action="store_true", help="Validate and chunk without writing to PostgreSQL.")
    parser.add_argument(
        "--skip-smoke-sections",
        action="store_true",
        help="Skip Selling Guide section smoke checks for parser debugging.",
    )
    return parser.parse_args()


if __name__ == "__main__":
    sys.exit(main())
