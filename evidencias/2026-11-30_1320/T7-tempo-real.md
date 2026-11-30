# Medição de tempo real - Módulo 3

Gerado em 30/11/2026 13:25:24, 30 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 17.3 | 53 | 4528 | 7437 | 1094 | 0.0206 | 0.0580 | 4.9536 | 4 | 99/2 às 13:25:08.658 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 2.1 | 16 | 227 | 331 | 1094 | 0.0035 | 0.0175 | 0.2483 | 0 | 103/2 às 13:25:08.953 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 809.8 | 1533 | 4070 | 4254 | 20 | 0.0192 | 0.0307 | 0.0814 | 0 | às 13:25:05.854 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 1047.5 | 1599 | 1676 | 7000 | 20 | 0.0245 | 0.0320 | 0.0335 | 0 | às 13:25:20.565 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 401.7 | 931 | 931 | 929 | 1 | 0.0009 | 0.0009 | 0.0009 | 0 | às 13:25:18.314 |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 32.4 | 74 | 74 | 136 | 2 | 0.0001 | 0.0001 | 0.0001 | 0 | às 13:25:20.712 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 6.1 | 42 | 47 | 46 | 10 | 0.0001 | 0.0004 | 0.0005 | 0 | às 13:25:13.834 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.0658**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.1396**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 5.3184**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 162 | 50.33 | 51.30 | 52.67 | 52.67 | 200 | 0 |
| Geração (ts) → tela (fim a fim) | 162 | 50.29 | 51.10 | 53.00 | 53.00 | 200 | 0 |
| Espera na fila de EVENTOS | 30 | 0.06 | 0.19 | 0.26 | 0.26 | 50 | 0 |
| Espera na fila de MEDIDAS | 8691 | 0.05 | 0.08 | 0.27 | 7.51 | 120 | 0 |
| Período real do tique (T = 50 ms) | 397 | 50.22 | 50.40 | 50.50 | 54.09 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 25 | 0.00 | 0.00 | 0.00 | 0.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 0/256, medidas 0/128
- Medidas descartadas (fila cheia): 0; eventos descartados: 0; pacotes inválidos: 0
- Watchdog: situação OK, reinícios do modelo 0, travas da tela 0 (pior 0 ms)
