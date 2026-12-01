# Medição de tempo real - Módulo 3

Gerado em 01/12/2026 15:51:58, 30 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 18.4 | 43 | 312 | 1079 | 1095 | 0.0223 | 0.0471 | 0.3416 | 1 | 99/2 às 15:51:48.935 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 2.0 | 11 | 100 | 2233 | 1095 | 0.0030 | 0.0120 | 0.1095 | 2 | 99/2 às 15:51:41.683 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 973.8 | 1892 | 5214 | 5337 | 20 | 0.0235 | 0.0378 | 0.1043 | 0 | às 15:51:39.896 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 1681.8 | 2700 | 3032 | 6389 | 20 | 0.0413 | 0.0540 | 0.0606 | 0 | às 15:51:48.985 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 355.1 | 1038 | 1038 | 1035 | 1 | 0.0010 | 0.0010 | 0.0010 | 0 | às 15:51:53.023 |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 43.0 | 529 | 529 | 616 | 2 | 0.0006 | 0.0011 | 0.0011 | 0 | às 15:51:43.720 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 7.3 | 27 | 31 | 34 | 10 | 0.0001 | 0.0003 | 0.0003 | 0 | às 15:51:39.754 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.0858**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.1533**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 0.6185**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 252 | 50.78 | 51.60 | 54.40 | 54.94 | 200 | 0 |
| Geração (ts) → tela (fim a fim) | 252 | 51.10 | 52.10 | 55.00 | 55.00 | 200 | 0 |
| Espera na fila de EVENTOS | 45 | 0.08 | 0.17 | 0.19 | 0.19 | 50 | 0 |
| Espera na fila de MEDIDAS | 13658 | 0.06 | 0.11 | 0.30 | 5.98 | 120 | 0 |
| Período real do tique (T = 50 ms) | 396 | 50.21 | 50.40 | 51.40 | 52.27 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 4 | 6.00 | 6.00 | 6.00 | 6.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 20 | 0.00 | 0.00 | 0.00 | 0.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 0/256, medidas 1/128
- Medidas descartadas (fila cheia): 0; eventos descartados: 0; pacotes inválidos: 0
- Watchdog: situação OK, reinícios do modelo 1, travas da tela 0 (pior 0 ms)
