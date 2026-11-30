# Medição de tempo real - Módulo 3

Gerado em 30/11/2026 13:35:40, 610 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 17.8 | 69 | 5127 | 19383 | 1095 | 0.0433 | 0.0756 | 5.6141 | 93 | 99/2 às 13:32:08.749 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 1.8 | 14 | 2140 | 27569 | 1095 | 0.0045 | 0.0153 | 2.3433 | 41 | 99/2 às 13:25:58.793 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 800.3 | 1537 | 4713 | 15334 | 20 | 0.0346 | 0.0307 | 0.0943 | 0 | às 13:25:41.060 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 1864.8 | 3394 | 7667 | 28230 | 20 | 0.0766 | 0.0679 | 0.1533 | 0 | às 13:26:04.260 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 336.8 | 774 | 3125 | 3123 | 1 | 0.0031 | 0.0008 | 0.0031 | 0 | às 13:35:31.660 |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 20.6 | 81 | 400 | 997 | 2 | 0.0004 | 0.0002 | 0.0008 | 0 | às 13:27:11.913 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 2.2 | 9 | 49 | 115 | 10 | 0.0001 | 0.0001 | 0.0005 | 0 | às 13:25:50.535 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.1330**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.1905**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 8.2094**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 11764 | 50.53 | 51.20 | 51.80 | 65.66 | 200 | 0 |
| Geração (ts) → tela (fim a fim) | 11764 | 50.96 | 52.10 | 52.10 | 65.00 | 200 | 0 |
| Espera na fila de EVENTOS | 2164 | 0.07 | 0.13 | 0.20 | 3.96 | 50 | 0 |
| Espera na fila de MEDIDAS | 643237 | 0.05 | 0.09 | 0.15 | 26.64 | 120 | 0 |
| Período real do tique (T = 50 ms) | 11958 | 50.17 | 50.30 | 50.50 | 64.24 | 60 | 1 |
| Comando manual: 102/10 → 102/11 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 197 | 6.01 | 6.10 | 6.10 | 7.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 930 | 0.01 | 0.10 | 0.10 | 1.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 1/256, medidas 5/128
- Medidas descartadas (fila cheia): 0; eventos descartados: 0; pacotes inválidos: 0
- Watchdog: situação OK, reinícios do modelo 0, travas da tela 0 (pior 0 ms)
