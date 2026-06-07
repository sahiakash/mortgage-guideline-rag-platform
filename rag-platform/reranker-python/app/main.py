from __future__ import annotations

import logging
import os
import threading
from contextlib import asynccontextmanager

from fastapi import FastAPI, HTTPException

from app.models import EmbeddingRequest, EmbeddingResponse, RerankRequest, RerankResponse
from app.providers import build_embedding_provider, build_provider

logger = logging.getLogger(__name__)

provider = build_provider()
embedding_provider = build_embedding_provider()
_embedding_ready = False
_reranker_ready = False
_embedding_error: str | None = None
_reranker_error: str | None = None
_warmup_lock = threading.Lock()


def _preload_enabled() -> bool:
    return os.getenv("RAG_PRELOAD_MODELS", "true").strip().lower() in {"1", "true", "yes"}


def _warmup_embedding() -> None:
    """Load embedding model so /retrieve does not time out on first query."""
    logger.info("Preloading embedding model: %s", embedding_provider.model_name)
    if hasattr(embedding_provider, "warmup"):
        embedding_provider.warmup()


def _warmup_reranker() -> None:
    logger.info("Preloading reranker model: %s", provider.model_name)
    if hasattr(provider, "warmup"):
        provider.warmup()


def _run_warmup() -> None:
    global _embedding_ready, _reranker_ready, _embedding_error, _reranker_error
    try:
        if _preload_enabled():
            _warmup_embedding()
        _embedding_ready = True
        logger.info("Embedding model ready")
    except Exception as exception:
        _embedding_error = str(exception)
        logger.exception("Embedding model warmup failed")
        return

    try:
        if _preload_enabled():
            _warmup_reranker()
        _reranker_ready = True
        logger.info("Reranker model ready")
    except Exception as exception:
        _reranker_error = str(exception)
        logger.exception("Reranker model warmup failed")


def _start_background_warmup() -> None:
    with _warmup_lock:
        thread = threading.Thread(target=_run_warmup, name="model-warmup", daemon=True)
        thread.start()


@asynccontextmanager
async def lifespan(_: FastAPI):
    if _preload_enabled():
        _start_background_warmup()
    else:
        global _embedding_ready, _reranker_ready
        logger.info("Skipping model preload (RAG_PRELOAD_MODELS=false)")
        _embedding_ready = True
        _reranker_ready = True
    yield


app = FastAPI(title="RAG Reranker", version="0.2.0", lifespan=lifespan)


@app.get("/health")
def health() -> dict[str, str]:
    if _embedding_error:
        status = "DOWN"
    elif _embedding_ready:
        status = "UP"
    else:
        status = "STARTING"
    payload = {
        "service": "rag-reranker",
        "status": status,
        "modelsReady": "true" if _embedding_ready else "false",
        "embeddingReady": "true" if _embedding_ready else "false",
        "rerankerReady": "true" if _reranker_ready else "false",
        "provider": provider.name,
        "model": provider.model_name,
        "embeddingProvider": embedding_provider.name,
        "embeddingModel": embedding_provider.model_name,
    }
    if _embedding_error:
        payload["embeddingError"] = _embedding_error
    if _reranker_error:
        payload["rerankerError"] = _reranker_error
    return payload


@app.post("/rerank", response_model=RerankResponse)
def rerank(request: RerankRequest) -> RerankResponse:
    if _reranker_error:
        raise HTTPException(status_code=503, detail=f"Reranker unavailable: {_reranker_error}")
    if not _reranker_ready:
        raise HTTPException(status_code=503, detail="Reranker model is still loading")
    try:
        return provider.rerank(request)
    except ValueError as exception:
        raise HTTPException(status_code=400, detail=str(exception)) from exception
    except Exception as exception:
        raise HTTPException(status_code=500, detail=str(exception)) from exception


@app.post("/embed", response_model=EmbeddingResponse)
def embed(request: EmbeddingRequest) -> EmbeddingResponse:
    if _embedding_error:
        raise HTTPException(status_code=503, detail=f"Embedding unavailable: {_embedding_error}")
    if not _embedding_ready:
        raise HTTPException(status_code=503, detail="Embedding model is still loading")
    try:
        return embedding_provider.embed(request)
    except ValueError as exception:
        raise HTTPException(status_code=400, detail=str(exception)) from exception
    except Exception as exception:
        raise HTTPException(status_code=500, detail=str(exception)) from exception
