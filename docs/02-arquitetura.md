# 02 — Arquitetura

```
┌──────────────── App Android (Kotlin/Compose) ────────────────┐
│ MapLibre (mapa OSM) · GPS 1 Hz · Busca · Rotas · Voz (TTS)   │
│ NavigationEngine → próxima manobra, desvio, próximo semáforo │
│ ProbeDetector → eventos anônimos stop / green_start / pass   │
│ SignalTimerCard → contador com fonte e confiança             │
└──────┬───────────────┬──────────────────┬────────────────────┘
       │ /route        │ /api (busca)     │ /v1/signals, /v1/probes
┌──────▼──────┐ ┌──────▼──────┐ ┌─────────▼──────────────────────┐
│ Valhalla    │ │ Photon      │ │ API Onda Verde (FastAPI)       │
│ OSM Centro- │ │ OSM         │ │ estimador de ciclo (Rayleigh)  │
│ Oeste, pt-BR│ │             │ │ planos oficiais (se houver)    │
└─────────────┘ └─────────────┘ │ SQLite → PostgreSQL ao escalar │
                                └────────────────────────────────┘
```

## Por que estas escolhas

| Decisão | Alternativas avaliadas | Motivo |
|---|---|---|
| **Kotlin nativo** | Flutter | GPS em primeiro plano, TTS e mapa nativo têm melhor desempenho e menos camadas; a funcionalidade central é Android-only por enquanto |
| **MapLibre + OSM** | Google Maps SDK, Mapbox | Sem custo por carregamento de mapa; OSM tem boa cobertura do DF e já marca semáforos; Mapbox/Google cobram por uso e restringem uso dos dados em apps próprios de navegação |
| **Valhalla auto-hospedado** | Mapbox Directions, Google Routes, OSRM | Instruções curva a curva em pt-BR, alternativas e frases prontas para voz; custo só de servidor; OSRM não gera textos em pt-BR tão completos |
| **Photon** | Nominatim, Google Places | Busca por digitação (autocomplete) sobre OSM; servidor público só para testes |
| **Python/FastAPI** | Kotlin/Ktor | Estimador numérico testado em Python; API pequena |

## Custos (ordem de grandeza)
- Mapa: OpenFreeMap (gratuito) em desenvolvimento; em produção, considere servir seus próprios tiles (Planetiler/PMTiles) ou contratar um provedor.
- Valhalla para o Centro-Oeste: um servidor com ~4 GB de RAM basta.
- Trânsito em tempo real: **não há fonte gratuita**. Opção comercial plugável: TomTom Traffic (camada já prevista, ativada por chave). Alternativa própria: velocidades médias a partir dos mesmos dados colaborativos (próxima etapa).

## Escalabilidade
- Trocar SQLite por PostgreSQL/PostGIS; cache de estado por semáforo (Redis, TTL 15 s).
- Particionar observações por dia; reter 30 dias (LGPD: minimização).
- O cálculo é por (semáforo, aproximação), trivialmente paralelizável.
