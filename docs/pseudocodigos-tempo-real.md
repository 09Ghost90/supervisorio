# Pseudocódigos novos do Módulo 3 (tempo real)

Quadros para a seção 3.4 do TR-03. Seguem a mesma forma dos Quadros 3.4.1.x. Cada um corresponde a uma classe do pacote `br.ufu.sctr` no GitHub.

## Quadro 3.4.4: fila dupla com prioridade e descarte (rede/FilaDupla)

```
constantes CAP_EVENTOS = 256, CAP_MEDIDAS = 128
estado     eventos, medidas: filas FIFO; trava; condição naoVazia, temEspaco

função ehMedida(tipo): retorna tipo ∈ {"99/1", "99/2"}

função colocarMedida(p):                       // chamada por τ1, nunca bloqueia
    com trava:
        descartada ← nulo
        se |medidas| = CAP_MEDIDAS:
            descartada ← medidas.removerPrimeiro()   // a mais antiga perde valor primeiro
        medidas.inserirFim(p)
        sinalizar naoVazia
    retorna descartada                          // τ1 conta o descarte no emissor de origem

função colocarEvento(p, esperaMaxMs):           // chamada por τ1, bloqueia no máximo esperaMaxMs
    com trava:
        prazo ← agora_ns() + esperaMaxMs
        enquanto |eventos| = CAP_EVENTOS:
            se agora_ns() ≥ prazo: retorna falso       // τ1 registra SEVERE e conta
            esperar temEspaco até prazo
        eventos.inserirFim(p)
        sinalizar naoVazia
    retorna verdadeiro

função tirar(timeoutMs):                        // chamada por τ2
    com trava:
        enquanto eventos e medidas vazias:
            se esperar naoVazia por timeoutMs expirou: retorna nulo
        se eventos não vazia:                   // eventos têm prioridade
            p ← eventos.removerPrimeiro(); sinalizar temEspaco
        senão:
            p ← medidas.removerPrimeiro()
    retorna p
```

## Quadro 3.4.5: seq, offset de relógio e jitter por emissor (modelo/RegistroEmissores)

Executado por τ1, antes de enfileirar, para que as duas filas não embaralhem a ordem do seq.

```
para cada emissor (modulo, idOrigem):
    ultimoSeq ← -1; perdidos, duplicados ← 0
    minAtraso ← +∞; offsetMs ← nulo
    n, media, m2, maxInt ← 0; ultimo991 ← 0      // Welford

função registrar(p):                            // retorna falso se o pacote deve ser ignorado
    e ← emissor de p
    se e.ultimoSeq ≥ 0:
        se p.seq = e.ultimoSeq: e.duplicados++; retorna falso
        se p.seq < e.ultimoSeq: e.ultimo991 ← 0            // emissor reiniciou
        senão se p.seq > e.ultimoSeq + 1: e.perdidos += p.seq − e.ultimoSeq − 1
    e.ultimoSeq ← p.seq

    atraso ← p.recebidoEm − p.ts                // relógio de parede dos dois lados
    e.minAtraso ← min(e.minAtraso, atraso)      // menor atraso = pacote com menos fila na rede

    se p.tipo = "99/1":
        se e.ultimo991 ≠ 0:
            x ← (p.recebidoNs − e.ultimo991) / 10⁶          // intervalo em ms, relógio monótono
            e.n++; d ← x − e.media
            e.media ← e.media + d / e.n
            e.m2 ← e.m2 + d · (x − e.media)
            e.maxInt ← max(e.maxInt, x)
        e.ultimo991 ← p.recebidoNs
    senão se p.tipo = "99/2":
        e.ultimo991 ← 0                         // modo evento interrompe a série de 99/1
    retorna verdadeiro

função fecharJanela():                          // τ8, a cada 10 s
    para cada emissor e:
        se e.minAtraso ≠ +∞:
            e.offsetMs ← e.minAtraso
            se |e.offsetMs| > 10 ms: avisar "verifique o NTP do emissor"
        e.minAtraso ← +∞
        se e.n > 0:
            e.jitterMs ← √(e.m2 / (e.n − 1))   (0 se e.n = 1)
            e.intervaloMedio ← e.media; e.intervaloMax ← e.maxInt
        zerar n, media, m2, maxInt
```

## Quadro 3.4.6: watchdog (tempo/Watchdog), tarefa τ7, período 500 ms, prioridade 10

```
constantes LIMITE_MODELO = 1000 ms, LIMITE_TELA = 200 ms, MAX_REINICIOS = 5
estado     batimentoModelo, batimentoTela (nanoTime); reinicios ← 0; situacao ← OK

// τ2 chama batimentoModelo() a cada volta do laço; o tique da tela chama batimentoTela().

a cada 500 ms:
    // modelo
    se a thread do modelo morreu:
        situacao ← MODELO_PAROU
        se reinicios < MAX_REINICIOS:
            reinicios++; registrar SEVERE; criar nova thread do modelo
    senão se agora − batimentoModelo > LIMITE_MODELO:
        situacao ← MODELO_TRAVADO               // a tela mostra a faixa DADOS CONGELADOS
    senão:
        situacao ← OK                            // a faixa some

    // tela (só depois do primeiro tique)
    se batimentoTela ≠ 0 e agora − batimentoTela > LIMITE_TELA:
        se ainda não registrado: registrar SEVERE com a pilha da EDT
    senão se estava travada:
        registrar a duração da trava; piorTravaTela ← max(...)
```

## Quadro 3.4.7: comando de chave com prazo soft e firm (rede/GerenciadorComandos)

```
constantes PERIODO_REENVIO = 50 ms, MAX_ENVIOS = 3
           META_SOFT = 100 ms, PRAZO_FIRM = 150 ms (= MAX_ENVIOS × PERIODO_REENVIO)

função comandar(idChave, acao):                 // EDT, quando o operador clica
    se a chave não está conectada na 5600: recusar com motivo
    se a chave já tem comando PENDENTE: recusar com motivo
    c ← novo comando(idComando novo, acao, envios ← 0, enviadoNs ← agora_ns())
    chave.estadoExibido ← PENDENTE
    agendar tentar(c) agora

função tentar(c):                               // τ5, prioridade 8
    se c já confirmado: retorna
    se c.envios = MAX_ENVIOS:                   // passou o prazo firm
        c.situacao ← SEM_RESPOSTA (a tela mostra INDEFINIDA); registrar aviso; retorna
    enviar 102/10 { idComando = c.id, idChave, acao, origemComando = "OPERADOR",
                    idEvento = "", tsMedida = 0 }
          à porta 5600 da chave (se a conexão caiu, registra aviso e conta o envio assim mesmo)
    c.envios++
    agendar tentar(c) daqui a PERIODO_REENVIO   // mesmo idComando: a chave não executa 2 vezes

função confirmar(idChave, idComando, resultado):  // τ2, ao aplicar um 102/11 (fila de eventos)
    c ← comando pendente com esse idComando; se não houver: retorna
    latencia ← (agora_ns() − c.enviadoNs) / 10⁶
    registrar latencia na estatística COMANDO
    se latencia > META_SOFT: registrar aviso (meta soft perdida)
    c.situacao ← resultado (EXECUTADO ou REJEITADO); cancelar reenvios
    // o estado exibido da chave vem do 102/11, nunca do comando enviado (RF04)
```

## Quadro 3.4.8: medição de C, R e utilização por tarefa (tempo/Tarefa)

```
para cada tarefa τ:
    hist_C, hist_R: histogramas em µs (janela de 10 s e acumulado após 10 s de aquecimento)
    cpuNoSegundo ← 0; ativacoesNoSegundo ← 0; taxaMax ← 0; Ureal ← 0

função inicio():
    cpu0 ← tempo de CPU da thread atual (ThreadMXBean)
    retorna agora_ns()

função fim(t0, contexto):
    R ← agora_ns() − t0                         // resposta: inclui preempção
    C ← tempo de CPU da thread − cpu0           // execução: só CPU desta thread
    hist_R.registrar(R); hist_C.registrar(C)
    cpuNoSegundo += C; ativacoesNoSegundo++
    se C > piorC e fora do aquecimento: piorC ← C; piorContexto ← contexto; piorHora ← agora

a cada 1 s (τ8):
    taxaMax ← max(taxaMax, ativacoesNoSegundo)
    Ureal ← max(Ureal, cpuNoSegundo / 1 s)
    zerar cpuNoSegundo, ativacoesNoSegundo

taxaReferencia(τ) ← 1000 / T se periódica; taxaMax medida se esporádica
U_Cmax ← Σ Cmax(τ) · taxaReferencia(τ)         // limite pessimista
U_Cp99 ← Σ Cp99(τ) · taxaReferencia(τ)         // estimativa estatística
U_real ← max, em 1 s, de Σ CPU gasta por todas as tarefas
Condição necessária com m núcleos: U ≤ m
```
