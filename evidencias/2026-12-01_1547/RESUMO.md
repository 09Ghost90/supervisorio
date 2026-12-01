# Evidências dos testes do Módulo 3

- Data: 01/12/2026 15:47
- Commit: 91763e6
- Máquina: Linux 6.18.44-fc-v1045, 4 núcleos; openjdk version "21.0.13.1" 2026-11-17

| Teste | Requisitos | O que faz | Resultado | Como foi conferido | Print |
|---|---|---|---|---|---|
| T1 | RF01–RF06, RNF04, RNF06 | Roteiro de 22 s: medidas, seq perdido e duplicado, inválidos, curto, CEP, chave em FALHA e MANUTENCAO | **APROVADO** | inválidos contados: 2; erros inesperados: 0 | T1-roteiro.png |
| T2 | RNF04, RF06 | 22 casos de robustez numa conexão (10 inválidos), silêncio de 4 s e linha cortada | **APROVADO** | inválidos contados pelo M3: 10 (o script enviou 10 que devem ser recusados); erros inesperados: 0; conexão muda fechada: sim; porta 5300 seguiu aberta: sim | T2-invalidos.png |
| T3 | RF07, RF08, RF09 | Chave 3 responde, chave 4 nunca responde; 104/1 do M4; 100/11 automático ao MU 1 | **APROVADO** | comandos à chave 3: 15; chave 4 INDEFINIDA após 3 envios: 16 vez(es); 100/11 ACEITO: 1 | T3-comandos.png |
| T4 | RNF01, RNF02 | 10 MUs (MU 1 a 1 ms), curto com 101/1 a cada 3 s, comando a cada 1 s, por 75 s | **APROVADO** | 82070 pacotes em 75.3 s (1090/s); fim a fim p99 53.10 ms; acima de 200 ms: 0; descartes: 0 | T4-carga.png |
| T5 | RNF07 (watchdog), RNF08 (eventos) | Modelo travado 3 s sob carga | **APROVADO** | faixa DADOS CONGELADOS: sim; voltou ao normal: sim; medidas descartadas na trava: 3142; eventos descartados: 0 | T5-dados-congelados.png |
| T6 | RNF07 (watchdog) | Thread do modelo morre com Error | **APROVADO** | watchdog reiniciou a thread: sim | T6-reinicio.png |
| T7 | RF06, RNF04 | 13 emissores param por 5 s e voltam | **APROVADO** | conexões encerradas e detectadas: 27; erros inesperados: 0 | T7a-desconectados.png, T7b-reconectados.png |
| T9 | RF07 (v1.2), RNF04, RNF08 | Falso M4: 104/2 a cada 500 ms, ~1.000 104/1/s por 5 s, condição pausada/em falha/removida, silêncio de 2,5 s, 104/2 inválido, reinício | **APROVADO** | relatórios aplicados: sim; FALHA no log: 1; atraso detectado: 1; 104/2 inválido recusado: 1; reinício detectado: 1; somas inconsistentes: 0; eventos descartados: 0; erros inesperados: 0 | T9a-modulo4.png, T9b-sem-relatorio.png |

**8 aprovados, 0 reprovados.** Os trechos de log de cada teste estão em Tn-log.txt e a saída dos módulos falsos em Tn-saida.txt.
