"""Importa semáforos do OpenStreetMap (tag highway=traffic_signals) para o banco.

Uso:  python -m app.osm_import            # Distrito Federal (padrão)
      python -m app.osm_import S W N E    # outra área

Dados © colaboradores do OpenStreetMap, licença ODbL — exiba a atribuição no app.
"""
from __future__ import annotations

import json
import os
import sys
import urllib.parse
import urllib.request

from .store import Store

OVERPASS = os.environ.get("OVERPASS_URL", "https://overpass-api.de/api/interpreter")
DF_BBOX = (-16.06, -48.29, -15.49, -47.30)  # S, W, N, E


def fetch(bbox: tuple[float, float, float, float]) -> list[tuple[int, float, float]]:
    s, w, n, e = bbox
    q = f'[out:json][timeout:120];node["highway"="traffic_signals"]({s},{w},{n},{e});out;'
    req = urllib.request.Request(
        OVERPASS, data=urllib.parse.urlencode({"data": q}).encode(),
        headers={"User-Agent": "OndaVerde/0.1 (importador de semáforos)"})
    with urllib.request.urlopen(req, timeout=180) as r:
        data = json.load(r)
    return [(el["id"], el["lat"], el["lon"]) for el in data["elements"] if el["type"] == "node"]


def main() -> None:
    bbox = tuple(map(float, sys.argv[1:5])) if len(sys.argv) == 5 else DF_BBOX
    rows = fetch(bbox)  # type: ignore[arg-type]
    store = Store(os.environ.get("ONDAVERDE_DB", "ondaverde.db"))
    store.upsert_signals(rows)
    print(f"{len(rows)} semáforos importados")


if __name__ == "__main__":
    main()
