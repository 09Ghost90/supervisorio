# Medição de tempo real - Módulo 3

Gerado em 01/12/2026 15:52:35, 30 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 22.6 | 48 | 4154 | 4240 | 1096 | 0.0273 | 0.0526 | 4.5528 | 2 | 99/2 às 15:52:19.311 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 3.0 | 12 | 227 | 1096 | 1096 | 0.0046 | 0.0132 | 0.2488 | 1 | 103/2 às 15:52:19.616 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 892.4 | 1878 | 3977 | 4004 | 20 | 0.0250 | 0.0376 | 0.0795 | 0 | às 15:52:16.209 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 1306.8 | 2109 | 2240 | 20126 | 20 | 0.0332 | 0.0422 | 0.0448 | 0 | às 15:52:27.960 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 433.0 | 1337 | 1337 | 1326 | 1 | 0.0013 | 0.0013 | 0.0013 | 0 | às 15:52:15.306 |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 31.9 | 61 | 61 | 59 | 2 | 0.0001 | 0.0001 | 0.0001 | 0 | às 15:52:29.553 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 6.6 | 36 | 75 | 73 | 10 | 0.0001 | 0.0004 | 0.0008 | 0 | às 15:52:30.900 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.0796**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.1473**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 4.9281**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 162 | 50.38 | 51.40 | 53.00 | 53.43 | 200 | 0 |
| Geração (ts) → tela (fim a fim) | 162 | 50.30 | 52.10 | 53.10 | 54.00 | 200 | 0 |
| Espera na fila de EVENTOS | 30 | 0.08 | 0.16 | 0.25 | 0.25 | 50 | 0 |
| Espera na fila de MEDIDAS | 8692 | 0.07 | 0.12 | 0.22 | 4.22 | 120 | 0 |
| Período real do tique (T = 50 ms) | 396 | 50.22 | 50.40 | 50.50 | 51.24 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 20 | 0.00 | 0.00 | 0.00 | 0.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 0/256, medidas 0/128
- Medidas descartadas (fila cheia): 0; eventos descartados: 0; pacotes inválidos: 0
- Watchdog: situação OK, reinícios do modelo 0, travas da tela 0 (pior 0 ms)
