import pytest
from fastapi.testclient import TestClient

from app.main import app
from app.providers import PlaceholderRerankerProvider
from app.models import Candidate, RerankRequest


@pytest.fixture(scope="module")
def client() -> TestClient:
    with TestClient(app) as test_client:
        yield test_client


def test_health_returns_provider_metadata(client: TestClient) -> None:
    response = client.get("/health")
    assert response.status_code == 200
    payload = response.json()
    assert payload["status"] == "UP"
    assert payload["modelsReady"] == "true"
    assert payload["provider"] in {"placeholder", "bge"}
    assert "model" in payload


def test_rerank_returns_top_k_candidates(client: TestClient) -> None:
    response = client.post(
        "/rerank",
        json={
            "query": "LTV ratios for principal residence",
            "top_k": 2,
            "candidates": [
                {"id": 1, "text": "unrelated income analysis", "score": 0.9},
                {"id": 2, "text": "principal residence maximum LTV ratio", "score": 0.4},
                {"id": 3, "text": "electronic records policy", "score": 0.8},
            ],
        },
    )
    assert response.status_code == 200
    payload = response.json()
    assert len(payload["results"]) == 2
    assert payload["results"][0]["id"] == 2
    assert payload["elapsed_ms"] >= 0


def test_placeholder_provider_prefers_lexical_overlap() -> None:
    provider = PlaceholderRerankerProvider()
    response = provider.rerank(
        RerankRequest(
            query="LTV ratios for principal residence",
            top_k=3,
            candidates=[
                Candidate(id=1, text="unrelated income analysis", score=0.9),
                Candidate(id=2, text="principal residence maximum LTV ratio", score=0.4),
            ],
        )
    )
    assert response.results[0].id == 2


def test_rerank_rejects_blank_query(client: TestClient) -> None:
    response = client.post(
        "/rerank",
        json={"query": " ", "top_k": 3, "candidates": []},
    )
    assert response.status_code == 422
