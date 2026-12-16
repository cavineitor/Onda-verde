import random
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.estimator import REACTION_S, Observation, estimate  # noqa: E402

T0 = 1_765_000_000.0


def synth(cycle, green, offset, n_green, n_pass, n_stop, span_s, jitter, seed=1):
    rnd = random.Random(seed)
    n_cycles = int(span_s // cycle)
    obs = []
    for k in rnd.sample(range(n_cycles), n_green):
        g = T0 + offset + k * cycle
        obs.append(Observation(g + REACTION_S + rnd.gauss(0, jitter), "green_start"))
    for _ in range(n_pass):
        k = rnd.randrange(n_cycles)
        obs.append(Observation(T0 + offset + k * cycle + rnd.uniform(2, green - 1), "pass"))
    for _ in range(n_stop):
        k = rnd.randrange(n_cycles)
        obs.append(Observation(T0 + offset + k * cycle + rnd.uniform(green + 1, cycle - 1), "stop"))
    return obs


def test_recupera_ciclo_e_verde():
    obs = synth(cycle=96, green=40, offset=13, n_green=30, n_pass=40, n_stop=30,
                span_s=7200, jitter=1.5)
    now = max(o.t for o in obs) + 60
    est = estimate(obs, now)
    assert est is not None
    assert abs(est.cycle_s - 96) < 0.3
    assert abs(est.green_s - 40) < 4
    assert est.confidence == "alta"
    # previsão do estado em vários instantes futuros
    erros = 0
    for dt in range(0, 900, 7):
        t = now + dt
        p = (t - (T0 + 13)) % 96
        real = "verde" if p < 40 else "vermelho"
        if abs(p - 40) < 5 or p < 5 or p > 91:
            continue  # perto da transição, tolerância
        erros += est.state_at(t)["state"] != real
    assert erros == 0


def test_nao_escolhe_submultiplo():
    obs = synth(cycle=120, green=50, offset=0, n_green=25, n_pass=0, n_stop=0,
                span_s=10800, jitter=2.0, seed=3)
    est = estimate(obs, max(o.t for o in obs) + 1)
    assert est is not None and abs(est.cycle_s - 120) < 0.5
    assert est.green_s is None  # sem eventos pass/stop não inventa o verde
    assert est.state_at(max(o.t for o in obs))["state"] == "desconhecido"


def test_semaforo_atuado_aleatorio_nao_publica():
    rnd = random.Random(7)
    obs = [Observation(T0 + rnd.uniform(0, 7200), "green_start") for _ in range(40)]
    assert estimate(obs, T0 + 7300) is None


def test_poucos_dados_nao_publica():
    obs = synth(cycle=90, green=35, offset=0, n_green=4, n_pass=3, n_stop=0,
                span_s=3600, jitter=1.0)
    assert estimate(obs, T0 + 3700) is None


def test_dados_velhos_nao_publica():
    obs = synth(cycle=90, green=35, offset=0, n_green=30, n_pass=10, n_stop=10,
                span_s=7200, jitter=1.0)
    assert estimate(obs, max(o.t for o in obs) + 7 * 3600) is None
