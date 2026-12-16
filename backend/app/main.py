"""API HTTP do Onda Verde.

Rodar:  uvicorn app.main:app --host 0.0.0.0 --port 8080
"""
from __future__ import annotations

import os
from typing import Literal

from fastapi import FastAPI, HTTPException, Query
from pydantic import BaseModel, Field

from . import service
from .store import Store

store = Store(os.environ.get("ONDAVERDE_DB", "ondaverde.db"))
app = FastAPI(title="Onda Verde API", version="0.1.0")


class ProbeEvent(BaseModel):
    signal_id: int
    bearing: float = Field(ge=0, lt=360)
    kind: Literal["green_start", "pass", "stop"]
    t: float


class ProbeBatch(BaseModel):
    events: list[ProbeEvent] = Field(max_length=200)


@app.get("/health")
def health():
    return {"ok": True}


@app.get("/v1/signals")
def signals(s: float = Query(...), w: float = Query(...),
            n: float = Query(...), e: float = Query(...)):
    if (n - s) > 0.5 or (e - w) > 0.5:
        raise HTTPException(400, "bbox grande demais")
    return {"signals": store.signals_in_bbox(s, w, n, e)}


@app.get("/v1/signals/{signal_id}/state")
def state(signal_id: int, bearing: float = Query(..., ge=0, lt=360)):
    if not store.signal_exists(signal_id):
        raise HTTPException(404, "semáforo desconhecido")
    return service.signal_state(store, signal_id, bearing)


@app.post("/v1/probes")
def probes(batch: ProbeBatch):
    n = service.ingest(store, [ev.model_dump() for ev in batch.events])
    return {"accepted": n}
