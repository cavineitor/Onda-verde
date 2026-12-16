# 01 — Análise inicial (Primeira Tarefa)

Data: 10/12/2026 · Escopo: Brasília (DF)

## 1. O que é tecnicamente possível descobrir analisando o APK da 99

**Possível com análise estática de um APK obtido legitimamente (ex.: baixado da Play Store pelo próprio usuário):**

| O que | Como | Valor para nós |
|---|---|---|
| Permissões, serviços, receivers | `AndroidManifest.xml` (apktool / aapt) | Mostra se o app usa localização em segundo plano, serviço em primeiro plano, etc. |
| SDKs e bibliotecas de terceiros | Nomes de pacotes em `classes*.dex` (JADX), `lib/*/*.so`, arquivos `META-INF/*.version` | Identifica motor de mapa (ex.: SDK próprio da DiDi, Google Maps, Mapbox), TTS, telemetria |
| Bibliotecas nativas | `lib/arm64-v8a/*.so` (nomes e símbolos exportados) | Indício de motor de renderização/roteamento próprio |
| Recursos visuais | `res/` (layouts, strings, drawables) | Strings como "semáforo", "sinal", "segundos" mostram **como** o recurso é apresentado (textos, estados) |
| Domínios de servidor | Strings no código/recursos | Saber que existe um endpoint não dá direito de usá-lo |

**O que o APK quase certamente NÃO revela:** a origem dos dados de semáforo. O cálculo do tempo é feito no servidor; o app só recebe e desenha. A 99 é controlada pela DiDi, e há registro público de que a 99 já entregou à Prefeitura de Porto Alegre (2019) um sistema de análise semafórica baseado nos dados de trajetos dos seus motoristas. O recurso de contagem regressiva foi relatado primeiro em Belo Horizonte e não em todos os semáforos — padrão compatível com **estimativa por dados de frota** (como fazem Amap e Baidu na China), e não com integração a centrais semafóricas. *Isto é inferência; a 99 não publicou como o recurso funciona.*

**Limites que adotamos (e por quê):**
- Não interceptar tráfego TLS nem remover *certificate pinning*: seria contornar mecanismo de segurança, como a própria missão proíbe.
- Não reutilizar código, recursos gráficos, endpoints ou chaves extraídos.
- Os Termos de Uso da 99 e a Lei de Software (Lei 9.609/1998) restringem engenharia reversa. **Consulte um advogado antes de decompilar** — e note que, como o dado está no servidor, o ganho técnico é pequeno.

**Conclusão prática:** a análise do APK serve, no máximo, para estudar a *experiência* (quando o contador aparece, que estados mostra). A tecnologia que importa — a estimativa do ciclo — precisa ser construída por nós. É o que este projeto faz.

## 2. Ferramentas

- **Análise (opcional):** JADX (decompilação para leitura), APKTool (manifesto/recursos), `aapt2 dump badging`, `strings`, `readelf` para `.so`.
- **App:** Android Studio (Ladybug ou mais novo), JDK 17, Kotlin 2.0, Jetpack Compose, MapLibre Native, Google Play Services Location, OkHttp.
- **Servidores:** Docker; Valhalla (rotas); Photon (busca); Python 3.12 + FastAPI (API de semáforos); Overpass/OSM (cadastro de semáforos).
- **Validação:** pytest (backend), JUnit (lógica do app), dispositivo Android real com GPS.

## 3. Como investigar a origem dos dados sem acessar sistemas privados

1. **Fontes públicas:** notícias, comunicados, patentes e artigos da DiDi/99 (feito; ver acima).
2. **Lei de Acesso à Informação (LAI, Lei 12.527/2011):** pedir ao Detran-DF e ao DER-DF, pelo Fala.BR / e-SIC do GDF:
   - se existe convênio ou fornecimento de dados semafóricos à 99/DiDi ou outras empresas;
   - os **planos semafóricos** (ciclo, verde por fase, horários de troca de plano) dos cruzamentos de tempo fixo.
3. **Pedido de parceria formal** ao Detran-DF para acesso a dados da futura central semafórica.
4. **Observação de campo legítima:** dirigir/observar e registrar eventos de parada e arrancada (é exatamente o que o app faz, de forma colaborativa).

## 4. Alternativas de dados para Brasília

| Fonte | Situação em dez/2026 | Usável já? |
|---|---|---|
| Central semafórica do Detran-DF (SPaT em tempo real) | Não existe ainda. Parque de 470 cruzamentos / 1.953 semáforos, sem monitoramento em tempo real; licitação de modernização (~R$ 118,5 mi, 5 anos) em andamento em 2026 | **Não.** Alvo futuro de parceria |
| Planos semafóricos via LAI | Possível pedir; equipamentos majoritariamente de tempo fixo | **Sim, com prazo** (resposta da LAI: até 20 + 10 dias) |
| Fornecedores comerciais de SPaT (ex.: Personal Signal Assistant, da TTS, hoje parte da Miovision) | Dependem de integração com a central da cidade — que o DF não tem | **Não** no DF hoje |
| Amap (Alibaba) | Anunciou em maio/2026 a expansão internacional da contagem regressiva; não há API pública para terceiros | **Não** como fornecedor |
| Dados colaborativos do próprio app (GPS) | Implementado neste projeto | **Sim**, mas exige usuários circulando (partida a frio) |
| OpenStreetMap (`highway=traffic_signals`) | Posição dos semáforos, sem tempos | **Sim** (cadastro) |

## 5. Arquitetura escolhida

Ver `02-arquitetura.md`. Resumo: **Kotlin nativo + MapLibre (mapa OSM) + Valhalla auto-hospedado (rotas, pt-BR) + Photon (busca) + API própria em Python** que estima ciclos de semáforos de tempo fixo a partir de eventos anônimos de GPS, com prioridade para planos oficiais quando existirem.

### Fontes consultadas
- Correio da Manhã — Detran-DF anuncia licitação para sinais inteligentes (jun/2026): https://www.correiodamanha.com.br/colunistas/brasilianas/2026/06/293208-brasilianas-detran-df-enfim-anuncia-licitacao-para-sinais-inteligentes.html
- Agência Brasília — Trânsito do DF terá semáforos inteligentes em 470 cruzamentos: https://agenciabrasilia.df.gov.br/w/transito-do-df-tera-semaforos-inteligentes-em-470-cruzamentos
- TI Inside — 99 entrega sistema de gestão inteligente de semáforos (Porto Alegre, 2019): https://tiinside.com.br/15/10/2019/99-entrega-sistema-de-gestao-inteligente-de-semaforos-no-brasil/
- Vídeo — 99 adiciona contagem de semáforo no mapa (BH): https://m.youtube.com/watch?v=gkKCZJH0Sm4
- China Daily — Amap leva a contagem regressiva ao exterior (mai/2026): https://global.chinadaily.com.cn/a/202605/20/WS6a0d9aaaa310d6866eb49c3a.html
- Liao et al. — SPaT Estimation with Large-Scale Floating Car Data (arXiv 2507.14190): https://arxiv.org/html/2507.14190v1
- Miovision — V2X Services / Personal Signal Assistant: https://miovision.com/wp-content/uploads/2024/08/Miovision-V2X-Services-Brochure.pdf
