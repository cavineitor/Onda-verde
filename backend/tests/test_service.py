import random
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app import service  # noqa: E402
from app.store import Store  # noqa: E402

NOW = 1_765_000_000.0


def make_store():
    st = Store(":memory:")
    st.upsert_signals([(42, -15.8, -47.9)])
    return st


def test_setores():
    assert service.approach_sector(0) == 0
    assert service.approach_sector(359) == 0
    assert service.approach_sector(90) == 2
    assert service.approach_sector(200) == 4


def test_sem_dados_nao_mostra_contagem():
    st = make_store()
    r = service.signal_state(st, 42, 90, now=NOW)
    assert r["available"] is False and "change_at" not in r


def test_fluxo_completo():
    st = make_store()
    rnd = random.Random(0)
    C, G, start = 100.0, 45.0, NOW - 7000
    evs = []
    for k in range(60):
        g = start + k * C
        if rnd.random() < 0.5:
            evs.append({"signal_id": 42, "bearing": 91, "kind": "green_start",
                        "t": g + 1.5 + rnd.gauss(0, 1.2)})
        evs.append({"signal_id": 42, "bearing": 88, "kind": "pass",
                    "t": g + rnd.uniform(3, G - 2)})
        evs.append({"signal_id": 42, "bearing": 90, "kind": "stop",
                    "t": g + rnd.uniform(G + 2, C - 2)})
    evs.append({"signal_id": 999, "bearing": 90, "kind": "pass", "t": NOW - 5})  # desconhecido
    evs.append({"signal_id": 42, "bearing": 90, "kind": "pass", "t": NOW + 3600})  # futuro
    assert service.ingest(st, evs, now=NOW) == len(evs) - 2

    r = service.signal_state(st, 42, 90, now=NOW)
    assert r["available"] and r["source"] == "colaborativo"
    assert abs(r["cycle_s"] - C) < 0.5
    p = (NOW - start) % C
    esperado = "verde" if p < G else "vermelho"
    assert r["state"] == esperado
    # outra aproximação (sentido oposto) não herda os dados
    assert service.signal_state(st, 42, 270, now=NOW)["available"] is False
