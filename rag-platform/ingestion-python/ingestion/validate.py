from __future__ import annotations

import argparse
import sys
from datetime import date
from pathlib import Path

from ingestion.pipeline import build_ingestion_result
from ingestion.validators import validate_ingestion_result


def main() -> int:
    args = _parse_args()
    published_date = date.fromisoformat(args.version)
    result = build_ingestion_result(
        pdf_path=Path(args.pdf),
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

    print(f"Document: {result.metadata.document_name}")
    print(f"Pages: {result.metadata.page_count}")
    print(f"Parent chunks: {len(result.parents)}")
    print(f"Child chunks: {len(result.children)}")

    if report.ok:
        print("Validation: PASS")
        return 0

    print("Validation: FAIL")
    issues = report.issues[:1] if args.fail_fast else report.issues
    for issue in issues:
        print(f"- {issue.code}: {issue.message}")
    return 1


def _parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Validate a Selling Guide PDF before ingestion.")
    parser.add_argument("--pdf", required=True, help="Path to the Selling Guide PDF.")
    parser.add_argument("--agency", default="Fannie_Mae", help="Agency metadata value.")
    parser.add_argument("--version", required=True, help="Guideline version/published date, YYYY-MM-DD.")
    parser.add_argument("--embedding-dimension", type=int, default=1024)
    parser.add_argument(
        "--embedding-provider",
        choices=["deterministic", "sentence-transformers", "bge"],
        default="deterministic",
        help="Embedding provider used for validation vectors.",
    )
    parser.add_argument("--embedding-model", default="BAAI/bge-m3", help="Sentence-transformers model name.")
    parser.add_argument("--fail-fast", action="store_true", help="Print only the first validation issue.")
    parser.add_argument(
        "--skip-smoke-sections",
        action="store_true",
        help="Skip Selling Guide section smoke checks for parser debugging.",
    )
    return parser.parse_args()


if __name__ == "__main__":
    sys.exit(main())
