# Medição de tempo real - Módulo 3

Gerado em 01/12/2026 15:48:03, 40 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 59.0 | 167 | 238 | 253 | 46 | 0.0030 | 0.0077 | 0.0109 | 0 | 99/1 às 15:47:36.094 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 11.0 | 121 | 234 | 285 | 46 | 0.0007 | 0.0056 | 0.0108 | 0 | 103/2 às 15:47:33.703 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 1249.6 | 3409 | 5248 | 17824 | 20 | 0.0381 | 0.0682 | 0.1050 | 0 | às 15:47:33.720 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 1987.7 | 5675 | 17285 | 17282 | 20 | 0.0804 | 0.1135 | 0.3457 | 0 | às 15:47:38.760 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 34.6 | 215 | 215 | 4785 | 2 | 0.0003 | 0.0004 | 0.0004 | 0 | às 15:47:54.151 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 5.1 | 22 | 62 | 60 | 10 | 0.0001 | 0.0002 | 0.0006 | 0 | às 15:47:48.997 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.1041**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.1956**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 0.4734**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 136 | 28.48 | 50.30 | 52.10 | 53.57 | 200 | 0 |
| Geração (ts) → tela (fim a fim) | 136 | 28.89 | 51.10 | 52.10 | 54.00 | 200 | 0 |
| Espera na fila de EVENTOS | 176 | 0.10 | 0.22 | 0.34 | 0.41 | 50 | 0 |
| Espera na fila de MEDIDAS | 366 | 0.13 | 0.24 | 0.32 | 0.57 | 120 | 0 |
| Período real do tique (T = 50 ms) | 595 | 50.24 | 50.40 | 51.70 | 54.83 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 1 | 6.00 | 6.00 | 6.00 | 6.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 25 | 0.00 | 0.00 | 0.00 | 0.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 0/256, medidas 0/128
- Medidas descartadas (fila cheia): 0; eventos descartados: 0; pacotes inválidos: 2
- Watchdog: situação OK, reinícios do modelo 0, travas da tela 0 (pior 0 ms)
