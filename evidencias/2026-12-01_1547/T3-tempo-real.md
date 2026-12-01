# Medição de tempo real - Módulo 3

Gerado em 01/12/2026 15:49:15, 20 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 215.6 | 344 | 344 | 738 | 5 | 0.0013 | 0.0017 | 0.0017 | 0 | 102/11 às 15:49:06.966 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 19.0 | 55 | 55 | 54 | 5 | 0.0001 | 0.0003 | 0.0003 | 0 | 102/11 às 15:49:06.966 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 673.9 | 2517 | 4556 | 4815 | 20 | 0.0167 | 0.0503 | 0.0911 | 0 | às 15:49:06.907 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 800.3 | 2580 | 10906 | 11198 | 20 | 0.0264 | 0.0516 | 0.2181 | 0 | às 15:49:06.513 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 229.7 | 884 | 884 | 882 | 8 | 0.0019 | 0.0071 | 0.0071 | 0 | às 15:49:11.005 |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 360.0 | 621 | 621 | 617 | 1 | 0.0006 | 0.0006 | 0.0006 | 0 | às 15:49:12.076 |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 35.8 | 172 | 172 | 164 | 2 | 0.0002 | 0.0003 | 0.0003 | 0 | às 15:49:14.238 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 6.5 | 31 | 31 | 60 | 10 | 0.0001 | 0.0003 | 0.0003 | 0 | às 15:49:08.690 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.0439**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.1123**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 0.3196**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 9 | 35.19 | 47.68 | 47.68 | 47.68 | 200 | 0 |
| Geração (ts) → tela (fim a fim) | 9 | 35.56 | 48.00 | 48.00 | 48.00 | 200 | 0 |
| Espera na fila de EVENTOS | 16 | 0.55 | 0.87 | 0.87 | 0.87 | 50 | 0 |
| Espera na fila de MEDIDAS | 4 | 0.65 | 0.88 | 0.88 | 0.88 | 120 | 0 |
| Período real do tique (T = 50 ms) | 198 | 50.23 | 50.40 | 51.70 | 52.53 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 4 | 11.73 | 12.63 | 12.63 | 12.63 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 5 | 0.00 | 0.00 | 0.00 | 0.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 0/256, medidas 0/128
- Medidas descartadas (fila cheia): 0; eventos descartados: 0; pacotes inválidos: 0
- Watchdog: situação OK, reinícios do modelo 0, travas da tela 0 (pior 0 ms)
