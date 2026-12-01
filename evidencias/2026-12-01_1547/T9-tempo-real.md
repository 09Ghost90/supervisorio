# Medição de tempo real - Módulo 3

Gerado em 01/12/2026 15:53:20, 40 s de execução. Valores acumulados depois dos 10 s de aquecimento do JIT.

- JVM: OpenJDK 64-Bit Server VM 21.0.13.1, coletores: ZGC Minor Cycles, ZGC Minor Pauses, ZGC Major Cycles, ZGC Major Pauses
- Opções da JVM: -Xms512m -Xmx512m -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -Xlog:gc*:file=logs/gc.log:uptime,level,tags:filecount=3,filesize=5m -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock
- Núcleos: 4

## Modelo de tarefas

C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).

| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U real (máx em 1 s) | U (Cp99) | U (Cmáx) | R > D | Pior C em |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| τ1 Leitura (por conexão) | esporádica | 1 | 1 | 9 | 84.8 | 312 | 3673 | 3830 | 22 | 0.0041 | 0.0069 | 0.0808 | 2 | 1/1 às 15:53:06.176 |
| τ2 Modelo (aplicar pacote) | esporádica | 1 | 1 | 9 | 84.6 | 2860 | 4455 | 4613 | 22 | 0.0050 | 0.0629 | 0.0980 | 5 | 104/2 às 15:53:04.975 |
| τ3 Tique da tela | periódica | 50 | 50 | 5 | 1427.6 | 3813 | 4815 | 10188 | 20 | 0.0457 | 0.0763 | 0.0963 | 0 | às 15:52:58.916 |
| τ4 Desenho do gráfico | periódica | 50 | 50 | 5 | 20.4 | 83 | 112 | 142 | 20 | 0.0009 | 0.0017 | 0.0022 | 0 | às 15:52:51.983 |
| τ5 Comando manual (102/10) | esporádica | 50 | 50 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ6 Heartbeat das conexões cliente | periódica | 1000 | 1000 | 8 | 0.0 | 0 | 0 | 0 | 0 | 0.0000 | 0.0000 | 0.0000 | 0 | - |
| τ7 Watchdog | periódica | 500 | 500 | 10 | 31.3 | 72 | 72 | 70 | 2 | 0.0001 | 0.0001 | 0.0001 | 0 | às 15:53:19.189 |
| τ8 Métricas | periódica | 100 | 100 | 2 | 5.3 | 27 | 38 | 315 | 10 | 0.0001 | 0.0003 | 0.0004 | 0 | às 15:53:06.521 |

Três medidas de utilização, da mais realista para a mais pessimista:

- **U real = 0.0487**: maior CPU gasta de fato em 1 s, somando todas as threads. É a carga que o processador viu.
- **U (Cp99) = Σ Cp99 × taxa máx = 0.1481**: estimativa estatística, ignora o 1% de ativações mais lentas.
- **U (Cmáx) = Σ Cmáx × taxa máx = 0.2779**: limite superior pessimista. Supõe que toda ativação, de todas as tarefas, gasta o pior C já visto, no mesmo segundo. Os C máximos são raros e isolados (veja "Pior C em").

Limite: com 4 núcleos, U ≤ 4 (com 1 núcleo, U ≤ 1). Para escalonabilidade com folga, olhar o U real e o U (Cp99).

## Latências

| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |
|---|---|---|---|---|---|---|---|
| Chegada no socket → tela (local) | 171 | 28.23 | 47.40 | 50.60 | 51.47 | 200 | 0 |
| Geração (ts) → tela (fim a fim) | 171 | 28.77 | 48.10 | 51.10 | 52.00 | 200 | 0 |
| Espera na fila de EVENTOS | 245 | 0.22 | 0.30 | 4.02 | 4.73 | 50 | 0 |
| Espera na fila de MEDIDAS | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 120 | 0 |
| Período real do tique (T = 50 ms) | 595 | 50.23 | 50.40 | 50.60 | 52.10 | 60 | 0 |
| Comando manual: 102/10 → 102/11 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 100 | 0 |
| Proteção: tsMedida → 101/1 no M3 | 0 | 0.00 | 0.00 | 0.00 | 0.00 | 42 | 0 |
| Pausa do GC (stop-the-world) | 20 | 0.00 | 0.00 | 0.00 | 0.00 | 10 | 0 |

## Filas, descartes e watchdog

- Maior ocupação: eventos 2/256, medidas 0/128
- Medidas descartadas (fila cheia): 0; eventos descartados: 0; pacotes inválidos: 1
- Watchdog: situação OK, reinícios do modelo 0, travas da tela 0 (pior 0 ms)
