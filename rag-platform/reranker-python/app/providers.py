from __future__ import annotations

import os
import re
import time
from abc import ABC, abstractmethod
from typing import List

from app.models import Candidate, EmbeddingRequest, EmbeddingResponse, RerankRequest, RerankResponse

TOKEN_RE = re.compile(r"[a-z0-9]+")


class RerankerProvider(ABC):
    @property
    @abstractmethod
    def name(self) -> str:
        raise NotImplementedError

    @property
    @abstractmethod
    def model_name(self) -> str:
        raise NotImplementedError

    @abstractmethod
    def rerank(self, request: RerankRequest) -> RerankResponse:
        raise NotImplementedError


class PlaceholderRerankerProvider(RerankerProvider):
    """Deterministic lexical overlap reranker for local tests and CI."""

    @property
    def name(self) -> str:
        return "placeholder"

    @property
    def model_name(self) -> str:
        return "placeholder-lexical-overlap"

    def rerank(self, request: RerankRequest) -> RerankResponse:
        started = time.perf_counter()
        query_tokens = _tokenize(request.query)
        scored: List[Candidate] = []
        for candidate in request.candidates:
            overlap = len(query_tokens & _tokenize(candidate.text))
            rerank_score = overlap / max(len(query_tokens), 1)
            scored.append(
                Candidate(
                    id=candidate.id,
                    text=candidate.text,
                    score=round(rerank_score, 8),
                )
            )
        scored.sort(key=lambda item: item.score, reverse=True)
        elapsed_ms = (time.perf_counter() - started) * 1000
        return RerankResponse(
            model=self.model_name,
            provider=self.name,
            elapsed_ms=round(elapsed_ms, 3),
            results=scored[: request.top_k],
        )


class BgeRerankerProvider(RerankerProvider):
    """Cross-encoder reranker using BGE when dependencies and model artifacts are available."""

    def __init__(self, model_name: str) -> None:
        self._model_name = model_name
        self._model = None

    @property
    def name(self) -> str:
        return "bge"

    @property
    def model_name(self) -> str:
        return self._model_name

    def _load_model(self):
        if self._model is not None:
            return self._model
        from sentence_transformers import CrossEncoder

        self._model = CrossEncoder(self._model_name)
        return self._model

    def warmup(self) -> None:
        self._load_model()

    def rerank(self, request: RerankRequest) -> RerankResponse:
        started = time.perf_counter()
        model = self._load_model()
        pairs = [(request.query, candidate.text) for candidate in request.candidates]
        raw_scores = model.predict(pairs)
        scored = [
            Candidate(
                id=candidate.id,
                text=candidate.text,
                score=round(float(raw_score), 8),
            )
            for candidate, raw_score in zip(request.candidates, raw_scores)
        ]
        scored.sort(key=lambda item: item.score, reverse=True)
        elapsed_ms = (time.perf_counter() - started) * 1000
        return RerankResponse(
            model=self.model_name,
            provider=self.name,
            elapsed_ms=round(elapsed_ms, 3),
            results=scored[: request.top_k],
        )


class EmbeddingProvider(ABC):
    @property
    @abstractmethod
    def name(self) -> str:
        raise NotImplementedError

    @property
    @abstractmethod
    def model_name(self) -> str:
        raise NotImplementedError

    @abstractmethod
    def embed(self, request: EmbeddingRequest) -> EmbeddingResponse:
        raise NotImplementedError


class SentenceTransformerEmbeddingProvider(EmbeddingProvider):
    """Local semantic embedding provider backed by sentence-transformers."""

    def __init__(self, model_name: str) -> None:
        self._model_name = model_name
        self._model = None

    @property
    def name(self) -> str:
        return "sentence-transformers"

    @property
    def model_name(self) -> str:
        return self._model_name

    def _load_model(self):
        if self._model is not None:
            return self._model
        from sentence_transformers import SentenceTransformer

        self._model = SentenceTransformer(self._model_name)
        return self._model

    def warmup(self) -> None:
        self._load_model()

    def embed(self, request: EmbeddingRequest) -> EmbeddingResponse:
        started = time.perf_counter()
        model = self._load_model()
        vector = model.encode(request.text, normalize_embeddings=True)
        elapsed_ms = (time.perf_counter() - started) * 1000
        return EmbeddingResponse(
            model=self.model_name,
            provider=self.name,
            elapsed_ms=round(elapsed_ms, 3),
            embedding=[round(float(value), 8) for value in vector.tolist()],
        )


def _tokenize(text: str) -> set[str]:
    return set(TOKEN_RE.findall(text.lower()))


def build_provider() -> RerankerProvider:
    provider_name = os.getenv("RERANKER_PROVIDER", "placeholder").strip().lower()
    model_name = os.getenv("RERANKER_MODEL", "BAAI/bge-reranker-base").strip()

    if provider_name == "bge":
        return BgeRerankerProvider(model_name)
    return PlaceholderRerankerProvider()


def build_embedding_provider() -> EmbeddingProvider:
    provider_name = os.getenv("EMBEDDING_PROVIDER", "sentence-transformers").strip().lower()
    model_name = os.getenv("EMBEDDING_MODEL", "BAAI/bge-m3").strip()

    if provider_name in {"sentence-transformers", "bge"}:
        return SentenceTransformerEmbeddingProvider(model_name)
    return SentenceTransformerEmbeddingProvider(model_name)
