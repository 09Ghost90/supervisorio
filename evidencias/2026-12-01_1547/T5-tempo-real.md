# Medição de tempo real - Módulo 3

Gerado em 01/12/2026 15:51:23, 30 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 18.0 | 66 | 2488 | 4021 | 1095 | 0.0243 | 0.0723 | 2.7244 | 3 | 99/2 às 15:51:08.092 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 2.2 | 12 | 217 | 1808 | 1095 | 0.0034 | 0.0131 | 0.2376 | 2 | 99/2 às 15:51:11.955 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 943.4 | 1811 | 6586 | 6609 | 20 | 0.0279 | 0.0362 | 0.1317 | 0 | às 15:51:04.141 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 1609.1 | 2589 | 3119 | 5073 | 20 | 0.0417 | 0.0518 | 0.0624 | 0 | às 15:51:16.540 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 324.8 | 1017 | 1017 | 1068 | 1 | 0.0010 | 0.0010 | 0.0010 | 0 | às 15:51:16.810 |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 112.9 | 2977 | 2977 | 2975 | 2 | 0.0030 | 0.0060 | 0.0060 | 0 | às 15:51:09.482 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 5.9 | 28 | 29 | 28 | 10 | 0.0001 | 0.0003 | 0.0003 | 0 | às 15:51:12.526 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.0832**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.1807**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 3.1633**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 183 | 63.66 | 51.40 | 56.10 | 2423.23 | 200 | 1 |
| Geração (ts) → tela (fim a fim) | 183 | 64.03 | 52.10 | 56.10 | 2424.00 | 200 | 1 |
| Espera na fila de EVENTOS | 45 | 348.21 | 2388.10 | 2388.10 | 2388.10 | 50 | 11 |
| Espera na fila de MEDIDAS | 9986 | 0.85 | 0.11 | 28.61 | 118.46 | 120 | 0 |
| Período real do tique (T = 50 ms) | 397 | 50.22 | 50.40 | 50.70 | 53.68 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 4 | 6.50 | 8.00 | 8.00 | 8.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 20 | 0.10 | 1.00 | 1.00 | 1.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 11/256, medidas 128/128
- Medidas descartadas (fila cheia): 3142; eventos descartados: 0; pacotes inválidos: 0
- Watchdog: situação OK, reinícios do modelo 0, travas da tela 0 (pior 0 ms)
