# 03 — Temporizador semafórico: método, limites e confiabilidade

## Como a previsão é feita (sem câmera)

1. **Cadastro:** semáforos do OpenStreetMap (`highway=traffic_signals`) importados para o backend.
2. **Coleta (opt-in):** durante a navegação, o app gera eventos anônimos perto de semáforos:
   - `stop` — parou como 1º da fila (≤ 15 m) → sinal fechado;
   - `green_start` — o 1º da fila voltou a andar → verde começou ~1,5 s antes;
   - `pass` — cruzou em movimento, sem ter parado → sinal aberto.
   Cada evento leva só: id do semáforo, direção de chegada, tipo e horário. Nenhum id de pessoa ou aparelho.
3. **Estimativa (backend):** para cada aproximação (setor de 45°), nas últimas 3 h:
   - busca o **ciclo** C que concentra os inícios de verde na mesma fase (estatística circular; z = n·R² de Rayleigh);
   - resolve a ambiguidade de submúltiplos (C/2 também "casa") preferindo o maior múltiplo sem perda;
   - estima o **verde** pelo percentil 95 das passagens e percentil 5 das paradas;
   - publica só com evidência: `alta` (z ≥ 20, R ≥ 0,85) ou `media` (z ≥ 12, R ≥ 0,70), e com observação de menos de 6 h.
4. **Plano oficial:** se o Detran-DF fornecer ciclo/verde de um cruzamento, ele tem prioridade (`confidence: oficial`); os eventos só ancoram o relógio.

Validação em simulação (repetível: `pytest backend/tests`): 0 falsos positivos em 300 cenários aleatórios (semáforo imprevisível) e 300/300 ciclos fixos recuperados com erro < 0,5 s, usando 20 observações em 2 h.

## O que o app mostra

| Situação | Exibição |
|---|---|
| Previsão `oficial` | Cor, segundos, horário da troca, "Fonte oficial" |
| Previsão `alta` / `media` | Cor, "≈" + segundos, ±margem, nº de observações |
| Ciclo conhecido, verde ainda não | "Próximo verde em ≈ N s" (âmbar), sem afirmar a cor atual |
| Sem evidência, semáforo atuado, sem rede > 60 s | "Sem dados de tempo" — **nenhum número** |

## Limitações (não escondidas)

- **Partida a frio:** sem usuários circulando, não há dados. Cada aproximação precisa de ~10–15 arrancadas em poucas horas para virar `media`. Mitigação: pedido LAI dos planos + frota parceira (táxis, entregadores) no lançamento.
- **Semáforos atuados/adaptativos** (incl. os futuros "inteligentes" do DF) não são previsíveis por estatística de ciclo; o estimador detecta e se recusa. Quando a central do Detran existir, a solução correta é integração SPaT autorizada.
- **Troca de plano por horário** (pico/vale/noite): a janela de 3 h acompanha a troca com atraso; o próximo passo é segmentar por tipo de dia e faixa horária.
- **Posição do nó OSM ≠ faixa de retenção**: gera viés constante, absorvido pela âncora.
- **Conversões:** a direção de chegada não distingue faixa de conversão com fase própria.
- **Trânsito em tempo real:** só via provedor pago (TomTom, chave opcional) nesta versão.
- **Fraude/ruído:** eventos falsos podem degradar a previsão. Próximos passos: assinatura de app (Play Integrity), limites por IP, rejeição de outliers.

## Privacidade (LGPD)
Coleta só com consentimento explícito (chave no app, desligada por padrão); sem identificadores; descarte após 30 dias (`Store.purge_older_than`). Publique uma política de privacidade antes de distribuir.
