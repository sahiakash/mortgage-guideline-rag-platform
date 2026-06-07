from __future__ import annotations

from abc import ABC, abstractmethod
import hashlib
import math


class EmbeddingProvider(ABC):
    model_name: str
    model_version: str
    dimension: int

    @abstractmethod
    def embed(self, text: str) -> list[float]:
        raise NotImplementedError


class DeterministicEmbeddingProvider(EmbeddingProvider):
    """Local placeholder embedding provider for offline validation and tests."""

    model_name = "deterministic-hash-embedding"
    model_version = "v1"

    def __init__(self, dimension: int = 1024) -> None:
        self.dimension = dimension

    def embed(self, text: str) -> list[float]:
        vector = [0.0] * self.dimension
        tokens = [token.lower() for token in text.split() if token.strip()]

        for token in tokens:
            digest = hashlib.sha256(token.encode("utf-8")).digest()
            index = int.from_bytes(digest[:4], byteorder="big") % self.dimension
            sign = 1.0 if digest[4] % 2 == 0 else -1.0
            vector[index] += sign

        norm = math.sqrt(sum(value * value for value in vector))
        if norm == 0:
            return vector
        return [round(value / norm, 8) for value in vector]


class SentenceTransformerEmbeddingProvider(EmbeddingProvider):
    """Local semantic embedding provider for production-like ingestion."""

    model_version = "v1"

    def __init__(self, model_name: str = "BAAI/bge-m3") -> None:
        from sentence_transformers import SentenceTransformer

        self.model_name = model_name
        self._model = SentenceTransformer(model_name)
        self.dimension = int(self._model.get_sentence_embedding_dimension())

    def embed(self, text: str) -> list[float]:
        vector = self._model.encode(text, normalize_embeddings=True)
        return [round(float(value), 8) for value in vector.tolist()]


def build_embedding_provider(
    provider: str = "deterministic",
    model_name: str = "BAAI/bge-m3",
    dimension: int = 1024,
) -> EmbeddingProvider:
    if provider.strip().lower() in {"sentence-transformers", "bge"}:
        return SentenceTransformerEmbeddingProvider(model_name=model_name)
    return DeterministicEmbeddingProvider(dimension=dimension)
