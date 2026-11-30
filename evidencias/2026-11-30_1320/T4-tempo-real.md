# Medição de tempo real - Módulo 3

Gerado em 30/11/2026 13:23:34, 80 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 17.8 | 64 | 243 | 4652 | 1099 | 0.0275 | 0.0703 | 0.2671 | 22 | 99/2 às 13:22:34.451 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 1.9 | 25 | 290 | 3931 | 1099 | 0.0037 | 0.0275 | 0.3187 | 6 | 99/2 às 13:22:48.579 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 945.6 | 1773 | 4790 | 8081 | 20 | 0.0237 | 0.0355 | 0.0958 | 0 | às 13:22:25.744 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 1866.9 | 3623 | 7282 | 11561 | 20 | 0.0641 | 0.0725 | 0.1456 | 0 | às 13:22:52.057 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 217.4 | 1033 | 1788 | 3991 | 4 | 0.0036 | 0.0041 | 0.0072 | 0 | às 13:23:30.802 |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 41.2 | 116 | 122 | 121 | 2 | 0.0001 | 0.0002 | 0.0002 | 0 | às 13:22:53.092 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 3.0 | 12 | 44 | 45 | 10 | 0.0001 | 0.0001 | 0.0004 | 0 | às 13:22:29.500 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.1074**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.2102**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 0.8350**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 1300 | 50.75 | 51.40 | 52.20 | 106.06 | 200 | 0 |
| Geração (ts) → tela (fim a fim) | 1300 | 51.24 | 52.10 | 53.10 | 106.00 | 200 | 0 |
| Espera na fila de EVENTOS | 304 | 0.07 | 0.12 | 0.17 | 1.95 | 50 | 0 |
| Espera na fila de MEDIDAS | 71128 | 0.10 | 0.09 | 0.21 | 79.86 | 120 | 0 |
| Período real do tique (T = 50 ms) | 1392 | 50.21 | 50.40 | 50.60 | 58.65 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 65 | 3.02 | 3.70 | 4.66 | 4.66 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 22 | 6.00 | 6.00 | 6.00 | 6.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 100 | 0.01 | 0.10 | 0.10 | 1.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 0/256, medidas 68/128
- Medidas descartadas (fila cheia): 0; eventos descartados: 0; pacotes inválidos: 0
- Watchdog: situação OK, reinícios do modelo 0, travas da tela 0 (pior 0 ms)
