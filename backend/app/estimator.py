"""
Estimador de ciclo semafórico a partir de eventos colaborativos (probe data).

Premissa: semáforo de TEMPO FIXO dentro da janela analisada (plano constante).
É o caso da maior parte do parque do DF hoje (controladores antigos, sem central).
Semáforos atuados/adaptativos NÃO são previsíveis por este método: o estimador
detecta isso (baixa concentração) e se recusa a publicar uma contagem.

Eventos usados (todos gerados pelo app, sem câmera):
  - "green_start": veículo parado na 1ª posição da fila começou a andar
                   (≈ início do verde + tempo de reação)
  - "pass":        veículo cruzou a linha de retenção em movimento, sem ter parado
                   (prova de que o sinal estava verde naquele instante)
  - "stop":        veículo parou na 1ª posição da fila (prova de vermelho/amarelo)

Nada aqui inventa dados: sem evidência estatística suficiente, retorna None.
"""
from __future__ import annotations

import math
from dataclasses import dataclass
from typing import Iterable, Optional, Sequence

REACTION_S = 1.5          # atraso médio entre o verde e o 1º veículo arrancar
C_MIN, C_MAX = 30.0, 200.0
Z_ALTA, Z_MEDIA = 20.0, 12.0          # estatística de Rayleigh z = n·R²
R_ALTA, R_MEDIA = 0.85, 0.70
MAX_ANCHOR_AGE_S = 6 * 3600           # sem observação recente, não publica
DOWNGRADE_AGE_S = 2 * 3600


@dataclass(frozen=True)
class Observation:
    t: float      # epoch em segundos (UTC)
    kind: str     # "green_start" | "pass" | "stop"


@dataclass(frozen=True)
class SignalEstimate:
    cycle_s: float
    anchor: float             # instante (epoch) de um início de verde
    green_s: Optional[float]  # None quando não há eventos suficientes p/ estimar
    concentration: float      # R (0..1)
    margin_s: float           # incerteza (desvio circular), em segundos
    n_green: int
    n_pass: int
    n_stop: int
    newest_obs: float
    confidence: str           # "alta" | "media"

    def state_at(self, now: float) -> dict:
        """Estado previsto no instante `now`."""
        c = self.cycle_s
        p = (now - self.anchor) % c
        next_green = now + (c - p)
        if self.green_s is None:
            return {"state": "desconhecido", "change_at": None,
                    "next_green_at": next_green}
        if p < self.green_s:
            return {"state": "verde", "change_at": now + (self.green_s - p),
                    "next_green_at": next_green}
        return {"state": "vermelho", "change_at": next_green,
                "next_green_at": next_green}


def _resultant(times: Sequence[float], c: float) -> tuple[float, float]:
    """Comprimento médio do vetor resultante R e ângulo médio para período c."""
    k = 2.0 * math.pi / c
    sx = sy = 0.0
    for t in times:
        a = t * k
        sx += math.cos(a)
        sy += math.sin(a)
    n = len(times)
    return math.hypot(sx, sy) / n, math.atan2(sy, sx)


def _quantile(xs: list[float], q: float) -> float:
    xs = sorted(xs)
    if not xs:
        raise ValueError("vazio")
    i = q * (len(xs) - 1)
    lo, hi = math.floor(i), math.ceil(i)
    return xs[lo] + (xs[hi] - xs[lo]) * (i - lo)


def find_cycle(times: Sequence[float]) -> tuple[float, float, float]:
    """Busca o período que maximiza a concentração de fase dos inícios de verde.

    O passo da busca é adaptativo: quanto maior o intervalo coberto pelas
    observações, mais fino precisa ser o passo para a fase não "escorregar".
    Em empate (submúltiplos sem ruído) prefere o maior ciclo.
    Retorna (ciclo, R, angulo_medio).
    """
    t0 = min(times)
    rel = [t - t0 for t in times]
    span = max(rel) or 1.0

    def step_for(c: float) -> float:
        # dispersão de fase máxima ≈ C/32 ao longo de toda a janela
        return max(0.002, c * c / (16.0 * span))

    def refine(c0: float) -> tuple[float, float, float]:
        s = step_for(c0)
        best_local = (c0, *_resultant(rel, c0))
        c = c0 - s
        while c <= c0 + s:
            r, ang = _resultant(rel, c)
            if r > best_local[1]:
                best_local = (c, r, ang)
            c += s / 20
        return best_local

    best = (0.0, -1.0, 0.0)
    c = C_MIN
    while c <= C_MAX:
        r, ang = _resultant(rel, c)
        if r >= best[1] - 1e-9:
            best = (c, r, ang)
        c += step_for(c)
    best = refine(best[0])

    # Ambiguidade de submúltiplos: se C/2 casa, C também casa (e com menos ruído
    # de fase). Prefere o maior múltiplo cuja concentração não piora.
    for m in (4, 3, 2):
        cm = best[0] * m
        if cm > C_MAX:
            continue
        cand = refine(cm)
        if cand[1] >= best[1] - 0.02:
            best = cand
            break
    c, r, ang = best
    anchor = t0 + (ang % (2 * math.pi)) / (2 * math.pi) * c
    return c, r, anchor


def estimate(observations: Iterable[Observation], now: float) -> Optional[SignalEstimate]:
    obs = [o for o in observations if o.t <= now]
    greens = [o.t - REACTION_S for o in obs if o.kind == "green_start"]
    passes = [o.t for o in obs if o.kind == "pass"]
    stops = [o.t for o in obs if o.kind == "stop"]
    if len(greens) < 6:
        return None

    cycle, r, anchor = find_cycle(greens)
    z = len(greens) * r * r
    if z >= Z_ALTA and r >= R_ALTA:
        conf = "alta"
    elif z >= Z_MEDIA and r >= R_MEDIA:
        conf = "media"
    else:
        return None  # sem evidência: provável semáforo atuado ou dados insuficientes

    newest = max(o.t for o in obs)
    age = now - newest
    if age > MAX_ANCHOR_AGE_S:
        return None
    if age > DOWNGRADE_AGE_S:
        if conf == "media":
            return None
        conf = "media"

    # duração do verde: evidências de verde (pass) e de vermelho (stop)
    green_s: Optional[float] = None
    pass_ph = [(t - anchor) % cycle for t in passes]
    stop_ph = [(t - anchor) % cycle for t in stops]
    upper_from_pass = _quantile(pass_ph, 0.95) if len(pass_ph) >= 5 else None
    lower_from_stop = _quantile(stop_ph, 0.05) if len(stop_ph) >= 5 else None
    if upper_from_pass is not None and lower_from_stop is not None:
        green_s = (upper_from_pass + lower_from_stop) / 2
    elif upper_from_pass is not None:
        green_s = upper_from_pass
    elif lower_from_stop is not None:
        green_s = lower_from_stop
    if green_s is not None:
        green_s = min(max(green_s, 5.0), cycle - 5.0)

    margin = math.sqrt(max(0.0, -2.0 * math.log(max(r, 1e-9)))) * cycle / (2 * math.pi)
    return SignalEstimate(
        cycle_s=round(cycle, 3), anchor=anchor, green_s=green_s, concentration=r,
        margin_s=round(margin, 1), n_green=len(greens), n_pass=len(passes),
        n_stop=len(stops), newest_obs=newest, confidence=conf,
    )


@dataclass(frozen=True)
class OfficialPlan:
    """Plano semafórico fornecido pelo órgão gestor (ex.: Detran-DF, via convênio
    ou Lei de Acesso à Informação). Ciclo e verde são exatos; o 'offset' absoluto
    pode vir do órgão ou ser ancorado por eventos colaborativos."""
    cycle_s: float
    green_s: float
    anchor: float


def estimate_with_plan(plan: OfficialPlan, observations: Iterable[Observation],
                       now: float) -> SignalEstimate:
    """Combina plano oficial (durações exatas) com âncora recente colaborativa."""
    greens = [o.t - REACTION_S for o in observations if o.kind == "green_start"]
    anchor = plan.anchor
    r = 1.0
    if len(greens) >= 3:
        _, ang = _resultant(greens, plan.cycle_s)
        r, _ = _resultant(greens, plan.cycle_s)
        anchor = (ang % (2 * math.pi)) / (2 * math.pi) * plan.cycle_s
    margin = math.sqrt(max(0.0, -2.0 * math.log(max(r, 1e-9)))) * plan.cycle_s / (2 * math.pi)
    return SignalEstimate(
        cycle_s=plan.cycle_s, anchor=anchor, green_s=plan.green_s, concentration=r,
        margin_s=round(margin, 1), n_green=len(greens), n_pass=0, n_stop=0,
        newest_obs=now, confidence="oficial",
    )
