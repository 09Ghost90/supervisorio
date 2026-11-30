# Medição de tempo real - Módulo 3

Gerado em 30/11/2026 13:22:07, 20 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 233.3 | 316 | 316 | 1256 | 5 | 0.0013 | 0.0016 | 0.0016 | 1 | 1/1 às 13:22:00.710 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 17.8 | 55 | 55 | 55 | 5 | 0.0001 | 0.0003 | 0.0003 | 0 | 102/11 às 13:21:58.282 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 671.6 | 1364 | 1877 | 3079 | 20 | 0.0159 | 0.0273 | 0.0375 | 0 | às 13:21:58.257 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 643.8 | 1106 | 4720 | 4717 | 20 | 0.0166 | 0.0221 | 0.0944 | 0 | às 13:21:57.809 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 241.3 | 995 | 995 | 993 | 8 | 0.0021 | 0.0080 | 0.0080 | 0 | às 13:22:02.323 |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 389.7 | 573 | 573 | 589 | 1 | 0.0006 | 0.0006 | 0.0006 | 0 | às 13:22:03.396 |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 35.6 | 75 | 75 | 73 | 2 | 0.0001 | 0.0002 | 0.0002 | 0 | às 13:22:00.611 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 5.7 | 12 | 12 | 11 | 10 | 0.0001 | 0.0001 | 0.0001 | 0 | às 13:21:58.422 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.0325**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.0601**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 0.1426**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 8 | 28.06 | 48.43 | 48.43 | 48.43 | 200 | 0 |
| Geração (ts) → tela (fim a fim) | 8 | 28.25 | 49.00 | 49.00 | 49.00 | 200 | 0 |
| Espera na fila de EVENTOS | 16 | 0.44 | 1.28 | 1.28 | 1.28 | 50 | 0 |
| Espera na fila de MEDIDAS | 4 | 0.44 | 0.62 | 0.62 | 0.62 | 120 | 0 |
| Período real do tique (T = 50 ms) | 197 | 50.23 | 50.40 | 50.70 | 50.96 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 4 | 11.43 | 11.62 | 11.62 | 11.62 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 5 | 0.00 | 0.00 | 0.00 | 0.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 0/256, medidas 0/128
- Medidas descartadas (fila cheia): 0; eventos descartados: 0; pacotes inválidos: 0
- Watchdog: situação OK, reinícios do modelo 0, travas da tela 0 (pior 0 ms)
