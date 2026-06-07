from __future__ import annotations

from typing import List

from pydantic import BaseModel, Field, field_validator


MAX_CANDIDATES = 50
MAX_TOP_K = 50


class Candidate(BaseModel):
    id: int
    text: str
    score: float = 0.0


class RerankRequest(BaseModel):
    query: str
    candidates: List[Candidate] = Field(default_factory=list)
    top_k: int = 5

    @field_validator("query")
    @classmethod
    def query_not_blank(cls, value: str) -> str:
        if not value or not value.strip():
            raise ValueError("query must not be blank")
        return value.strip()

    @field_validator("top_k")
    @classmethod
    def top_k_in_range(cls, value: int) -> int:
        if value < 1 or value > MAX_TOP_K:
            raise ValueError(f"top_k must be between 1 and {MAX_TOP_K}")
        return value

    @field_validator("candidates")
    @classmethod
    def candidates_within_limit(cls, value: List[Candidate]) -> List[Candidate]:
        if len(value) > MAX_CANDIDATES:
            raise ValueError(f"candidates must not exceed {MAX_CANDIDATES}")
        return value


class RerankResponse(BaseModel):
    model: str
    provider: str
    elapsed_ms: float
    results: List[Candidate]


class EmbeddingRequest(BaseModel):
    text: str

    @field_validator("text")
    @classmethod
    def text_not_blank(cls, value: str) -> str:
        if not value or not value.strip():
            raise ValueError("text must not be blank")
        return value.strip()


class EmbeddingResponse(BaseModel):
    model: str
    provider: str
    elapsed_ms: float
    embedding: List[float]
