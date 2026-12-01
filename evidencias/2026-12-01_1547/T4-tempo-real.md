# Medição de tempo real - Módulo 3

Gerado em 01/12/2026 15:50:44, 80 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 18.1 | 42 | 2349 | 8814 | 1098 | 0.0261 | 0.0461 | 2.5792 | 15 | 99/2 às 15:50:03.333 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 2.1 | 13 | 716 | 6320 | 1098 | 0.0040 | 0.0143 | 0.7862 | 5 | 99/2 às 15:50:03.330 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 947.2 | 1752 | 4035 | 4116 | 20 | 0.0243 | 0.0350 | 0.0807 | 0 | às 15:49:35.052 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 2161.0 | 3824 | 7877 | 30114 | 20 | 0.0727 | 0.0765 | 0.1575 | 0 | às 15:50:01.421 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 183.1 | 832 | 1187 | 1185 | 4 | 0.0024 | 0.0033 | 0.0047 | 0 | às 15:50:40.154 |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 38.2 | 84 | 84 | 400 | 2 | 0.0002 | 0.0002 | 0.0002 | 0 | às 15:50:12.907 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 3.1 | 14 | 39 | 37 | 10 | 0.0001 | 0.0001 | 0.0004 | 0 | às 15:49:49.740 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.1195**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.1755**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 3.6089**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 1302 | 50.71 | 51.40 | 52.40 | 59.87 | 200 | 0 |
| Geração (ts) → tela (fim a fim) | 1302 | 51.00 | 52.10 | 53.10 | 60.00 | 200 | 0 |
| Espera na fila de EVENTOS | 304 | 0.09 | 0.14 | 0.47 | 4.91 | 50 | 0 |
| Espera na fila de MEDIDAS | 71146 | 0.05 | 0.10 | 0.18 | 8.88 | 120 | 0 |
| Período real do tique (T = 50 ms) | 1393 | 50.21 | 50.40 | 51.20 | 59.11 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 65 | 3.14 | 3.60 | 10.10 | 10.10 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 22 | 5.36 | 6.00 | 6.00 | 6.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 80 | 0.00 | 0.00 | 0.00 | 0.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 0/256, medidas 1/128
- Medidas descartadas (fila cheia): 0; eventos descartados: 0; pacotes inválidos: 0
- Watchdog: situação OK, reinícios do modelo 0, travas da tela 0 (pior 0 ms)
