# Medição de tempo real - Módulo 3

Gerado em 30/11/2026 13:20:55, 40 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 60.6 | 187 | 331 | 1323 | 45 | 0.0032 | 0.0084 | 0.0149 | 1 | 99/1 às 13:20:35.051 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 5.8 | 39 | 175 | 174 | 45 | 0.0005 | 0.0018 | 0.0079 | 0 | 103/2 às 13:20:26.155 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 577.8 | 1271 | 7701 | 7891 | 20 | 0.0186 | 0.0254 | 0.1540 | 0 | às 13:20:26.823 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 1348.3 | 2822 | 5968 | 5963 | 20 | 0.0451 | 0.0564 | 0.1194 | 0 | às 13:20:46.213 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 34.8 | 87 | 87 | 86 | 2 | 0.0001 | 0.0002 | 0.0002 | 0 | às 13:20:55.169 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 4.3 | 17 | 30 | 25 | 10 | 0.0001 | 0.0002 | 0.0003 | 0 | às 13:20:45.682 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.0600**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.0924**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 0.2966**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 125 | 26.16 | 49.30 | 50.90 | 51.51 | 200 | 0 |
| Geração (ts) → tela (fim a fim) | 125 | 26.34 | 49.10 | 51.10 | 52.00 | 200 | 0 |
| Espera na fila de EVENTOS | 152 | 0.06 | 0.18 | 0.27 | 0.32 | 50 | 0 |
| Espera na fila de MEDIDAS | 366 | 0.14 | 0.22 | 0.66 | 5.43 | 120 | 0 |
| Período real do tique (T = 50 ms) | 595 | 50.23 | 50.40 | 50.60 | 53.97 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 1 | 6.00 | 6.00 | 6.00 | 6.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 20 | 0.00 | 0.00 | 0.00 | 0.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 0/256, medidas 0/128
- Medidas descartadas (fila cheia): 0; eventos descartados: 0; pacotes inválidos: 2
- Watchdog: situação OK, reinícios do modelo 0, travas da tela 0 (pior 0 ms)
