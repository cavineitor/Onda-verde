"""Persistência em SQLite (troque por PostgreSQL/PostGIS ao escalar)."""
from __future__ import annotations

import sqlite3
import threading
from typing import Iterable, Optional

from .estimator import Observation, OfficialPlan

SCHEMA = """
CREATE TABLE IF NOT EXISTS signals (
    id      INTEGER PRIMARY KEY,          -- id do nó no OpenStreetMap
    lat     REAL NOT NULL,
    lon     REAL NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_signals_latlon ON signals(lat, lon);

-- Eventos anônimos: nenhum identificador de usuário/dispositivo é gravado.
CREATE TABLE IF NOT EXISTS observations (
    signal_id INTEGER NOT NULL,
    approach  INTEGER NOT NULL,           -- setor de 45° da direção de chegada (0..7)
    kind      TEXT NOT NULL CHECK (kind IN ('green_start','pass','stop')),
    t         REAL NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_obs ON observations(signal_id, approach, t);

-- Planos oficiais (somente se obtidos de forma autorizada junto ao órgão gestor).
CREATE TABLE IF NOT EXISTS official_plans (
    signal_id INTEGER NOT NULL,
    approach  INTEGER NOT NULL,
    cycle_s   REAL NOT NULL,
    green_s   REAL NOT NULL,
    anchor    REAL NOT NULL,
    source    TEXT NOT NULL,              -- ex.: "Detran-DF ofício nº ..."
    PRIMARY KEY (signal_id, approach)
);
"""


class Store:
    def __init__(self, path: str):
        self._db = sqlite3.connect(path, check_same_thread=False)
        self._db.executescript(SCHEMA)
        self._lock = threading.Lock()

    def upsert_signals(self, rows: Iterable[tuple[int, float, float]]) -> int:
        with self._lock, self._db:
            cur = self._db.executemany(
                "INSERT OR REPLACE INTO signals(id, lat, lon) VALUES (?,?,?)", rows)
            return cur.rowcount

    def signals_in_bbox(self, s: float, w: float, n: float, e: float,
                        limit: int = 2000) -> list[dict]:
        cur = self._db.execute(
            "SELECT id, lat, lon FROM signals WHERE lat BETWEEN ? AND ? "
            "AND lon BETWEEN ? AND ? LIMIT ?", (s, n, w, e, limit))
        return [{"id": r[0], "lat": r[1], "lon": r[2]} for r in cur]

    def signal_exists(self, signal_id: int) -> bool:
        return self._db.execute("SELECT 1 FROM signals WHERE id=?",
                                (signal_id,)).fetchone() is not None

    def add_observations(self, rows: Iterable[tuple[int, int, str, float]]) -> int:
        with self._lock, self._db:
            cur = self._db.executemany(
                "INSERT INTO observations(signal_id, approach, kind, t) VALUES (?,?,?,?)",
                rows)
            return cur.rowcount

    def observations(self, signal_id: int, approach: int, since: float) -> list[Observation]:
        cur = self._db.execute(
            "SELECT t, kind FROM observations WHERE signal_id=? AND approach=? AND t>=? "
            "ORDER BY t", (signal_id, approach, since))
        return [Observation(t=r[0], kind=r[1]) for r in cur]

    def official_plan(self, signal_id: int, approach: int) -> Optional[OfficialPlan]:
        r = self._db.execute(
            "SELECT cycle_s, green_s, anchor FROM official_plans "
            "WHERE signal_id=? AND approach=?", (signal_id, approach)).fetchone()
        return OfficialPlan(*r) if r else None

    def purge_older_than(self, t: float) -> int:
        with self._lock, self._db:
            return self._db.execute("DELETE FROM observations WHERE t < ?", (t,)).rowcount
