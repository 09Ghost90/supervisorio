# Medição de tempo real - Módulo 3

Gerado em 30/11/2026 13:24:13, 30 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 17.0 | 67 | 1617 | 2382 | 1097 | 0.0248 | 0.0735 | 1.7738 | 6 | 99/2 às 13:23:58.483 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 1.5 | 9 | 101 | 622 | 1097 | 0.0028 | 0.0099 | 0.1108 | 0 | 99/2 às 13:23:53.580 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 871.1 | 1922 | 5897 | 6126 | 20 | 0.0245 | 0.0384 | 0.1179 | 0 | às 13:23:54.522 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 1323.7 | 2081 | 2522 | 18537 | 20 | 0.0325 | 0.0416 | 0.0504 | 0 | às 13:24:04.159 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 395.6 | 1290 | 1290 | 1288 | 1 | 0.0013 | 0.0013 | 0.0013 | 0 | às 13:24:07.288 |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 90.8 | 2327 | 2327 | 2425 | 2 | 0.0024 | 0.0047 | 0.0047 | 0 | às 13:23:59.865 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 5.7 | 21 | 27 | 26 | 10 | 0.0001 | 0.0002 | 0.0003 | 0 | às 13:24:09.177 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.0711**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.1696**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 2.0592**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 186 | 62.39 | 51.30 | 56.10 | 2277.41 | 200 | 1 |
| Geração (ts) → tela (fim a fim) | 186 | 62.82 | 52.10 | 57.10 | 2278.00 | 200 | 1 |
| Espera na fila de EVENTOS | 45 | 312.65 | 2244.51 | 2244.51 | 2244.51 | 50 | 11 |
| Espera na fila de MEDIDAS | 10180 | 0.79 | 0.09 | 26.70 | 118.57 | 120 | 0 |
| Período real do tique (T = 50 ms) | 396 | 50.23 | 50.40 | 51.90 | 54.30 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 4 | 6.00 | 6.00 | 6.00 | 6.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 25 | 0.04 | 0.10 | 1.00 | 1.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 11/256, medidas 128/128
- Medidas descartadas (fila cheia): 3142; eventos descartados: 0; pacotes inválidos: 0
- Watchdog: situação OK, reinícios do modelo 0, travas da tela 0 (pior 0 ms)
