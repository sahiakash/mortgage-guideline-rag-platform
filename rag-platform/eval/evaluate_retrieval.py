from __future__ import annotations

import argparse
import json
import sys
from dataclasses import dataclass
from pathlib import Path
from urllib import error, request


@dataclass(frozen=True)
class CaseResult:
    case_id: str
    expected_sections: set[str]
    returned_sections: list[str]

    @property
    def first_hit_rank(self) -> int | None:
        for index, section_id in enumerate(self.returned_sections, start=1):
            if section_id in self.expected_sections:
                return index
        return None


def main() -> int:
    args = parse_args()
    cases = json.loads(args.gold_set.read_text())
    results = [evaluate_case(args.base_url, case) for case in cases]
    print_report(results)
    return 0 if all(result.first_hit_rank is not None for result in results) else 1


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Evaluate retrieval against expected guideline sections.")
    parser.add_argument(
        "--gold-set",
        type=Path,
        default=Path(__file__).with_name("retrieval_gold_set.json"),
        help="Path to retrieval gold-set JSON.",
    )
    parser.add_argument("--base-url", default="http://127.0.0.1:8088", help="RAG backend base URL.")
    return parser.parse_args()


def evaluate_case(base_url: str, case: dict) -> CaseResult:
    payload = {
        "query": case["query"],
        "agency": case.get("agency", "Fannie_Mae"),
        "topK": case.get("topK", 5),
        "currentOnly": case.get("currentOnly", True),
    }
    if case.get("sectionId"):
        payload["sectionId"] = case["sectionId"]

    response = post_json(f"{base_url.rstrip('/')}/api/rag/retrieve", payload)
    returned_sections = [result.get("sectionId") for result in response.get("results", []) if result.get("sectionId")]
    return CaseResult(
        case_id=case["id"],
        expected_sections=set(case["expectedSectionIds"]),
        returned_sections=returned_sections,
    )


def post_json(url: str, payload: dict) -> dict:
    body = json.dumps(payload).encode("utf-8")
    http_request = request.Request(
        url,
        data=body,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    try:
        with request.urlopen(http_request, timeout=60) as response:
            return json.loads(response.read().decode("utf-8"))
    except error.URLError as exception:
        raise RuntimeError(f"Failed to call {url}: {exception}") from exception


def print_report(results: list[CaseResult]) -> None:
    total = len(results)
    hits = [result for result in results if result.first_hit_rank is not None]
    recall_at_k = len(hits) / total if total else 0.0
    reciprocal_rank_sum = sum(1 / result.first_hit_rank for result in hits if result.first_hit_rank)
    mrr = reciprocal_rank_sum / total if total else 0.0

    print(f"cases={total}")
    print(f"recall@k={recall_at_k:.3f}")
    print(f"mrr={mrr:.3f}")
    print()

    for result in results:
        rank = result.first_hit_rank
        status = "PASS" if rank is not None else "FAIL"
        print(
            f"{status} {result.case_id}: "
            f"expected={sorted(result.expected_sections)} "
            f"rank={rank} "
            f"returned={result.returned_sections}"
        )


if __name__ == "__main__":
    sys.exit(main())
