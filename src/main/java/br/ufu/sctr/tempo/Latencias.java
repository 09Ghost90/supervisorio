package br.ufu.sctr.tempo;

import java.util.List;

// Grandezas de tempo medidas pelo supervisório, com a meta (limite) de cada uma.
// Todas são registradas com System.nanoTime(), menos as que comparam com o ts do emissor
// (fim a fim e proteção), que precisam do relógio de parede e dependem do NTP.
public final class Latencias {

    // RNF01: do pacote chegar no socket até aparecer na tela (só dentro do M3).
    public static final Estatistica TELA = new Estatistica("Chegada no socket → tela (local)", 200, 2000, 100);

    // Fim a fim: do instante em que o emissor gerou o pacote (ts) até a tela. Inclui o emissor,
    // a rede e a diferença dos relógios (por isso depende do NTP).
    public static final Estatistica FIM_A_FIM = new Estatistica("Geração (ts) → tela (fim a fim)", 200, 2000, 100);

    // Quanto um pacote espera entre chegar e começar a ser aplicado, por fila.
    public static final Estatistica ESPERA_EVENTOS = new Estatistica("Espera na fila de EVENTOS", 50, 2000, 10);
    public static final Estatistica ESPERA_MEDIDAS = new Estatistica("Espera na fila de MEDIDAS", 120, 2000, 10);

    // Tarefa periódica τ3: intervalo real entre dois tiques (ideal = 50 ms). A diferença é o jitter de liberação.
    public static final Estatistica PERIODO_TIQUE = new Estatistica("Período real do tique (T = 50 ms)", 60, 2000, 100);

    // RF09, tarefa firm: do 1º envio do 102/10 até o 102/11 ser aplicado. Meta do contrato: 100 ms.
    public static final Estatistica COMANDO = new Estatistica("Comando manual: 102/10 → 102/11", 100, 2000, 100);

    // Vista pelo M3: do ts da medida que disparou (tsMedida) até o 101/1 chegar aqui.
    // Referência: orçamento de 42 ms do caminho crítico (contrato, seção 7).
    public static final Estatistica PROTECAO = new Estatistica("Proteção: tsMedida → 101/1 no M3", 42, 2000, 100);

    // Pausas do coletor de lixo (stop-the-world). Resolução do Java: 1 ms.
    public static final Estatistica PAUSA_GC = new Estatistica("Pausa do GC (stop-the-world)", 10, 2000, 100);

    public static final List<Estatistica> TODAS = List.of(TELA, FIM_A_FIM, ESPERA_EVENTOS, ESPERA_MEDIDAS,
            PERIODO_TIQUE, COMANDO, PROTECAO, PAUSA_GC);

    private Latencias() {
    }
}
