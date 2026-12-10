# Onda Verde — navegação com temporizador de semáforos (Brasília/DF)

App Android independente (Kotlin) com mapa, GPS, busca, rotas curva a curva com alternativas, voz em pt-BR e **contador semafórico** baseado em fontes legítimas: planos oficiais (quando fornecidos) e estimativa colaborativa por GPS. Nada de câmera; nada de contagem inventada.

```
android/   app (Kotlin, Compose, MapLibre)
backend/   API de semáforos (Python/FastAPI) + estimador + testes
docs/      01-analise · 02-arquitetura · 03-semaforos-e-transito
docker-compose.yml   Valhalla (rotas) + API
```

## Como rodar

### 1. Servidores
```bash
docker compose up -d                       # Valhalla baixa o mapa do Centro-Oeste e constrói os tiles
docker compose exec api python -m app.osm_import   # importa os semáforos do DF (OpenStreetMap)
curl localhost:8080/health
```

### 2. App
1. Abra `android/` no Android Studio (ele baixa o Gradle Wrapper e as dependências).
   Sem Android Studio: `cd android && gradle wrapper && ./gradlew assembleDebug`.
2. Crie `android/local.properties` com o IP da máquina dos servidores:
   ```
   ondaverde.api=http://192.168.0.10:8080
   ondaverde.valhalla=http://192.168.0.10:8002
   # opcional: ondaverde.tomtomKey=SUA_CHAVE  (camada de trânsito)
   ```
3. Instale no aparelho: `./gradlew installDebug`. Pesquise um destino ou mantenha o dedo pressionado no mapa.

### 3. Testes
```bash
cd backend && pip install -r requirements.txt && pytest    # estimador + serviço
cd android && ./gradlew test                                # lógica de navegação e contador
```

## Estado desta versão (0.1.0)

| Item | Estado |
|---|---|
| Mapa, GPS, busca, rotas + alternativas, curva a curva, voz, recálculo | Implementado |
| Semáforos na rota, contador com fonte/confiança, atualização dinâmica | Implementado |
| Coleta colaborativa opt-in + estimador de ciclo | Implementado e testado em simulação |
| Trânsito em tempo real | Só com chave TomTom (opcional) |
| Dados oficiais do Detran-DF | Depende de pedido LAI / parceria (ver docs/01) |

**Verificado:** 8 testes do backend (pytest) e 8 testes da lógica Kotlin (geometria, motor de navegação, detector de eventos, projeção do contador) passando. **Não verificado:** build Android completo e execução em aparelho — o ambiente de desenvolvimento não tinha Android SDK; faça o primeiro build no Android Studio.

Mapa © colaboradores do OpenStreetMap (ODbL).
