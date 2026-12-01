# Módulo 3: supervisório (SCTR, UFU/FEELT)

Supervisório em Java/Swing do trabalho de Sistemas em Tempo Real. Ele recebe, numa única tela, os pacotes de todos os módulos: medidas das merge units (M1), eventos de proteção (M2), condições e relatório periódico do M4 (104/1 e 104/2), alarmes do CEP (M5a) e estado das chaves (M6). Também comanda as chaves e parametriza os MUs. É **soft real time**: a meta é mostrar qualquer pacote em até 200 ms. O comando de chave tem prazo **firm** de 150 ms.

![Tela do supervisório durante o teste de carga](docs/tela-supervisorio.png)

## Requisitos para compilar e rodar

| Ferramenta | Versão usada | Para quê |
|---|---|---|
| JDK | 21 (Temurin) | Compilar e rodar. O ZGC geracional precisa do Java 21 ou mais novo |
| Maven | 3.9 | Dependências (Jackson 2.20) e compilação |
| GNU make | 4.x | Atalhos de execução e teste (Linux) |
| Python | 3.10 ou mais novo, só biblioteca padrão | Módulos falsos usados nos testes |

## Compilar e rodar

```
make build          # mvn compile
make run            # abre a janela em "Parado"; clique em Iniciar
make iniciar        # já abre monitorando
make run-rt         # java direto, com ZGC, heap fixo de 512 MB e log de GC (recomendado)
make iniciar-rt     # o mesmo, já monitorando
make help           # todos os alvos
```

Sem make, o mesmo que `make iniciar` é:

```
mvn -q compile exec:java -Dexec.mainClass=br.ufu.sctr.Main -Dexec.args=--iniciar \
    -Dsctr.hostMU=localhost -Dsctr.hostChaves=localhost
```

## Portas e configuração

| Porta | Papel do M3 | Quem está do outro lado |
|---|---|---|
| 5300 | Servidor TCP, um JSON por linha | Todos os módulos enviam para cá |
| 5100 | Cliente (100/11, parametrização) | Módulo 1 |
| 5600 | Cliente (102/10, comando de chave) | Módulo 6, uma conexão por chave |

Os hosts do M1 e do M6 entram por variável: `make iniciar-rt HOST_MU=192.168.0.20 HOST_CHAVES=192.168.0.31`. `make ip` mostra o IP deste PC para passar aos colegas e `make verificar` confere que a 5300 está aberta.

## Testes reproduzíveis

Abra o supervisório num terminal e rode o teste em outro. Os scripts ficam em `mockTestes/` e simulam os outros módulos seguindo o contrato de pacotes.

| Comando | O que prova | Resultado esperado |
|---|---|---|
| `make teste-roteiro` | Funcionamento geral (22 s): medidas, seq perdido e duplicado, pacotes inválidos, curto no MU 3, alarme do CEP, chave em FALHA e MANUTENCAO, emissor desconectado | Tela mostra cada caso; contadores de perdidos, duplicados e inválidos sobem |
| `make teste-comandos` | Comando de chave e parametrização: chave 3 responde, chave 4 nunca responde | Chave 3 confirma; chave 4 fica INDEFINIDA após 3 envios |
| `make teste-carga DUR=60` | 10 MUs, MU 1 em modo evento (1.000 pacotes/s) | Tela fluida, nenhuma medida descartada |
| `make teste-rt DUR=75` | Medição de tempo real: carga, curto de 180 A a cada 3 s com 101/1 do falso M2, comando a cada 1 s | `logs/tempo-real.md` com latências p95/p99 e tabela de tarefas |

Para o `teste-rt`, abra antes com `make iniciar-rt EXTRA=-Dsctr.teste.comandos=1000`, que comanda a chave a cada 1 s.

### Plano de testes automático (T1 a T8)

`make evidencias` roda sozinho os testes T1 a T7 e o T9 (cerca de 5 min): abre o supervisório do zero para cada teste, roda o cenário, tira um print da tela, fecha e confere o log. `make evidencias LONGO=1` inclui o T8 (10 min de carga, memória). Tudo fica em `evidencias/<data>/`, com o `RESUMO.md` dizendo o que cada teste prova e se passou.

A última execução está em [`evidencias/2026-12-01_1547/RESUMO.md`](evidencias/2026-12-01_1547/RESUMO.md): T1 a T7 e T9, 8 aprovados, 0 reprovados. O T8 (memória, 10 min) foi aprovado em [`evidencias/2026-11-30_1320`](evidencias/2026-11-30_1320/RESUMO.md).

| Teste | Requisitos | Cenário |
|---|---|---|
| T1 | RF01 a RF06, RNF04, RNF06 | Roteiro com todos os tipos de pacote e os casos de erro |
| T2 | RNF04, RF06 | 22 casos de robustez numa conexão, silêncio de 4 s e linha cortada |
| T3 | RF07, RF08, RF09 | Chave que responde, chave que nunca responde, 104/1 e 100/11 |
| T4 | RNF01, RNF02, RNF09 | 1.090 pacotes/s por 75 s com curto e comando a cada 1 s |
| T5 | RNF07, RNF08 | Modelo travado 3 s sob carga |
| T6 | RNF07 | Thread do modelo morre |
| T7 | RF06, RNF04 | 13 emissores caem e voltam |
| T8 | RNF03 | 10 min de carga, memória a cada 10 s |
| T9 | RF07 (v1.2), RNF04, RNF08 | Falso M4: 104/2 a cada 500 ms, rajada de ~1.000 104/1/s, condição pausada, em falha e removida, silêncio, 104/2 inválido e reinício do M4 |

Testes de falha do próprio supervisório (o watchdog deve agir em até 1 s):

```
make iniciar-rt EXTRA=-Dsctr.teste.falha=travar   # trava o modelo aos 15 s: faixa DADOS CONGELADOS
make iniciar-rt EXTRA=-Dsctr.teste.falha=morrer   # mata o modelo aos 15 s: watchdog reinicia a thread
```

## Módulo 4: relatório 104/2 (contrato v1.2)

O Módulo 4 manda, pela mesma conexão na 5300, o `1/1` a cada 1 s, o `104/1` quando uma condição é atendida e o `104/2` a cada 500 ms. O `104/2` traz os contadores **acumulados** desde que o M4 abriu (total, por condição e por dispositivo), então o supervisório mostra sempre o último e não soma nada. Na área (3), aba **Módulo 4: ocorrências**:

- resumo com o total, a taxa por segundo (diferença entre relatórios nos últimos 2 s), as condições pausadas ou em falha, os pacotes analisados pelo M4 e a idade do último relatório;
- tabela por condição (acumulado), com o estado (ATIVA, PAUSADA em cinza, FALHA em vermelho) e os dispositivos;
- barras por dispositivo (acumulado), com os nomes da especificação do M4 (`"3"` = MU 3, `"6#4"` = Chave 4, `"2#1"` = M2, `"3#1"` = operador do M3).

Sem `104/2` por mais de 3 intervalos (1,5 s), ou com o M4 desconectado, o resumo fica âmbar com "SEM RELATÓRIO" e o log registra "104/2 atrasado". Um reinício do M4 (seq ou contadores menores) é detectado e a taxa recomeça. A aba **Módulo 4: avisos (104/1)** continua listando cada aviso. Numa rajada de `104/1` (até ~1.000/s no pior caso do M4), o aviso só entra na fila prioritária se ela estiver abaixo da metade; os que ficam de fora aparecem como "104/1 resumidos" no rodapé, sem perda de informação, porque o total chega no `104/2` seguinte.

Teste: `make teste-m4` (ou `make teste-m4 RAJADA=1`) com o supervisório aberto.

## Onde ficam os resultados

- **Tela:** abas Emissores (offset de relógio, jitter, perdidos), Tarefas (C, R e utilização por thread) e Latências (p50, p95, p99 e máximo).
- **`logs/tempo-real.md`:** as mesmas tabelas, regravadas a cada 10 s e ao fechar. Os 10 primeiros segundos são aquecimento do JIT e ficam fora do acumulado.
- **`logs/gc.log`:** cada pausa do coletor de lixo.
- **`logs/supervisorio*.log`:** log da aplicação.

## Organização do código (`src/main/java/br/ufu/sctr`)

| Pacote | Responsabilidade |
|---|---|
| `pacote` | Leitura e validação do JSON (cabeçalho comum e corpo por tipo) |
| `rede` | Servidor 5300, uma thread de leitura por conexão, fila dupla (eventos com prioridade, medidas com descarte da mais antiga), clientes 5100 e 5600, comandos e parametrização |
| `modelo` | Thread única que aplica os pacotes; buffers circulares por MU, eventos, chaves, alarmes, emissores; retrato imutável para a tela |
| `tela` | Janela Swing, tique de 50 ms, gráfico de corrente e tabelas |
| `controle` | Máquina de estados Parado, Abrindo porta, Monitorando, Encerrando |
| `tempo` | Modelo de tarefas, medição de C e R, histogramas de latência, watchdog, monitor de GC, prioridades, log limitado |

## Modelo de tarefas

| Tarefa | Ativação | T ou intervalo mínimo (ms) | D (ms) | Prioridade |
|---|---|---|---|---|
| τ1 Leitura (uma por conexão) | Esporádica | 1 | 1 | 9 |
| τ2 Modelo (aplicar pacote) | Esporádica | 1 | 1 | 9 |
| τ3 Tique da tela | Periódica | 50 | 50 | 5 |
| τ4 Desenho do gráfico | Periódica | 50 | 50 | 5 |
| τ5 Comando manual (102/10) | Esporádica | 50 | 50 | 8 |
| τ6 Heartbeat das conexões cliente | Periódica | 1000 | 1000 | 8 |
| τ7 Watchdog | Periódica | 500 | 500 | 10 |
| τ8 Métricas | Periódica | 100 | 100 | 2 |

No Linux, as prioridades Java só valem com `sudo make run-rt PRIO=1` (`-XX:ThreadPriorityPolicy=1`), e mesmo assim viram valores de nice, não SCHED_FIFO.

## Documentação

O relatório técnico (TR-03: requisitos, diagramas, algoritmos e plano de testes) e o contrato de pacotes entre os módulos são entregues à parte, junto com o trabalho.
