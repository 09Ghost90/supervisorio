# Medição de tempo real - Módulo 3

Gerado em 30/11/2026 13:24:49, 30 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 17.0 | 45 | 189 | 444 | 1095 | 0.0227 | 0.0493 | 0.2070 | 0 | 99/2 às 13:24:31.517 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 1.7 | 9 | 131 | 5452 | 1095 | 0.0026 | 0.0099 | 0.1434 | 2 | 101/1 às 13:24:32.445 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 939.7 | 1754 | 6041 | 6294 | 20 | 0.0226 | 0.0351 | 0.1208 | 0 | às 13:24:30.184 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 1435.0 | 2187 | 2410 | 16944 | 20 | 0.0355 | 0.0437 | 0.0482 | 0 | às 13:24:41.334 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 367.1 | 982 | 982 | 980 | 1 | 0.0010 | 0.0010 | 0.0010 | 0 | às 13:24:42.945 |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 54.3 | 768 | 768 | 867 | 2 | 0.0008 | 0.0015 | 0.0015 | 0 | às 13:24:34.021 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 5.7 | 36 | 37 | 35 | 10 | 0.0001 | 0.0004 | 0.0004 | 0 | às 13:24:44.839 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.0732**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.1408**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 0.5223**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 245 | 50.61 | 51.40 | 53.90 | 59.67 | 200 | 0 |
| Geração (ts) → tela (fim a fim) | 245 | 50.74 | 52.10 | 54.10 | 60.00 | 200 | 0 |
| Espera na fila de EVENTOS | 45 | 0.10 | 0.22 | 1.36 | 1.36 | 50 | 0 |
| Espera na fila de MEDIDAS | 13290 | 0.05 | 0.08 | 0.22 | 5.49 | 120 | 0 |
| Período real do tique (T = 50 ms) | 396 | 50.23 | 50.40 | 51.20 | 54.24 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 4 | 5.25 | 6.00 | 6.00 | 6.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 20 | 0.00 | 0.00 | 0.00 | 0.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 0/256, medidas 0/128
- Medidas descartadas (fila cheia): 0; eventos descartados: 0; pacotes inválidos: 0
- Watchdog: situação OK, reinícios do modelo 1, travas da tela 0 (pior 0 ms)
