"""Ask Sakhi on the hub: a protocol question answered by the local model when it is up and its answer passes the checks."""
from __future__ import annotations

from fastapi import APIRouter, HTTPException, status
from fastapi.concurrency import run_in_threadpool
from pydantic import BaseModel, Field

from app.api.deps import CurrentPrincipal
from app.services import rag

router = APIRouter(prefix="/v1/ask", tags=["ask"])


class AskBody(BaseModel):
    question: str = Field(min_length=2, max_length=600)


@router.post("")
async def ask(body: AskBody, who: CurrentPrincipal) -> dict:  # noqa: ARG001  (any enrolled worker may ask; nothing is stored)
    try:
        result = await run_in_threadpool(rag.answer, body.question)
    except FileNotFoundError:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "the protocol library is not installed on this hub") from None
    return result.public()


@router.get("/status")
async def ask_status(who: CurrentPrincipal) -> dict:  # noqa: ARG001
    return {"model": rag.get_settings().rag_model, "model_available": await run_in_threadpool(rag.ollama_available)}
