"""Regras de negócio independentes de framework web (testáveis sem FastAPI)."""
from __future__ import annotations

import time
from typing import Optional

from .estimator import estimate, estimate_with_plan
from .store import Store

WINDOW_S = 3 * 3600          # janela de observações usada no estimador
MAX_EVENT_SKEW_S = 120       # evento com relógio muito adiantado é descartado
MAX_EVENT_AGE_S = 24 * 3600  # upload atrasado demais é descartado
VALID_FOR_S = 20             # o app deve reconsultar após isso


def approach_sector(bearing_deg: float) -> int:
    return int(((bearing_deg % 360) + 22.5) // 45) % 8


def ingest(store: Store, events: list[dict], now: Optional[float] = None) -> int:
    now = now or time.time()
    rows = []
    for ev in events:
        t = float(ev["t"])
        if t > now + MAX_EVENT_SKEW_S or t < now - MAX_EVENT_AGE_S:
            continue
        if ev["kind"] not in ("green_start", "pass", "stop"):
            continue
        sid = int(ev["signal_id"])
        if not store.signal_exists(sid):
            continue
        rows.append((sid, approach_sector(float(ev["bearing"])), ev["kind"], t))
    return store.add_observations(rows) if rows else 0


def signal_state(store: Store, signal_id: int, bearing: float,
                 now: Optional[float] = None) -> dict:
    now = now or time.time()
    ap = approach_sector(bearing)
    obs = store.observations(signal_id, ap, now - WINDOW_S)
    base = {"signal_id": signal_id, "approach": ap, "server_now": now}

    plan = store.official_plan(signal_id, ap)
    est = estimate_with_plan(plan, obs, now) if plan else estimate(obs, now)
    if est is None:
        return {**base, "available": False,
                "reason": "dados insuficientes ou semáforo não previsível",
                "observations": len(obs)}

    st = est.state_at(now)
    return {
        **base,
        "available": True,
        "state": st["state"],                 # verde | vermelho | desconhecido
        "change_at": st["change_at"],         # epoch da próxima troca (ou null)
        "next_green_at": st["next_green_at"],
        "cycle_s": est.cycle_s,
        "green_s": est.green_s,
        "margin_s": est.margin_s,
        "confidence": est.confidence,         # oficial | alta | media
        "source": "oficial" if plan else "colaborativo",
        "observations": len(obs),
        "valid_until": now + VALID_FOR_S,
    }
