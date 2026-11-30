package br.ufu.sctr.tempo;

import java.util.List;

import static br.ufu.sctr.tempo.Tarefa.Ativacao.ESPORADICA;
import static br.ufu.sctr.tempo.Tarefa.Ativacao.PERIODICA;

// Modelo de tarefas do Módulo 3 (TR-03). Cada linha é uma tarefa de tempo real do programa.
// Classificação: o supervisório é SOFT real-time (perder a meta de 200 ms degrada a tela, não
// causa dano); o comando manual de chave é FIRM (resposta depois do prazo não tem valor: após
// 3 x 50 ms a chave é declarada INDEFINIDA).
public final class Tarefas {

    public static final Tarefa LEITURA = new Tarefa("τ1 Leitura (por conexão)", ESPORADICA, 1, 1,
            Prioridades.LEITURA, "1 linha NDJSON: JSON, cabeçalho, seq, enfileirar. Chegada mínima 1 ms (99/2)");

    public static final Tarefa MODELO = new Tarefa("τ2 Modelo (aplicar pacote)", ESPORADICA, 1, 1,
            Prioridades.MODELO, "1 pacote da fila aplicado ao estado; agregado de todas as conexões");

    public static final Tarefa TIQUE = new Tarefa("τ3 Tique da tela", PERIODICA, 50, 50,
            Prioridades.TELA, "Retrato do modelo + tabelas (EDT). Divide os 50 ms com τ4");

    public static final Tarefa DESENHO = new Tarefa("τ4 Desenho do gráfico", PERIODICA, 50, 50,
            Prioridades.TELA, "paintComponent do gráfico de corrente (EDT)");

    public static final Tarefa COMANDO = new Tarefa("τ5 Comando manual (102/10)", ESPORADICA, 50, 50,
            Prioridades.COMANDOS, "Envio/reenvio do 102/10; FIRM: 3 envios x 50 ms");

    public static final Tarefa HEARTBEAT = new Tarefa("τ6 Heartbeat das conexões cliente", PERIODICA, 1000, 1000,
            Prioridades.CLIENTES, "1/1 nas portas 5600/5100 e reconexão a cada 500 ms");

    public static final Tarefa WATCHDOG = new Tarefa("τ7 Watchdog", PERIODICA, 500, 500,
            Prioridades.WATCHDOG, "Confere batimento do modelo e da tela");

    public static final Tarefa METRICAS = new Tarefa("τ8 Métricas", PERIODICA, 100, 100,
            Prioridades.METRICAS, "Amostra filas, taxas e escreve o relatório");

    public static final List<Tarefa> TODAS = List.of(LEITURA, MODELO, TIQUE, DESENHO, COMANDO, HEARTBEAT, WATCHDOG, METRICAS);

    private Tarefas() {
    }

    private static volatile double utilizacaoRealMax = 0;

    // Fecha o segundo de todas as tarefas e guarda a maior utilização REAL total (CPU gasta em 1 s,
    // somando todas as threads). É a medida que se compara com o número de núcleos.
    public static void rolarSegundo() {
        double soma = 0;
        for (Tarefa t : TODAS) {
            t.rolarSegundo();
            soma += t.utilizacaoRealUltimo();
        }
        if (!Estatistica.aquecendo() && soma > utilizacaoRealMax) {
            utilizacaoRealMax = soma;
        }
    }

    public static double utilizacaoTotalReal() {
        return utilizacaoRealMax;
    }

    // U = soma de C_max/T de todas as tarefas (limite superior pessimista: supõe que TODA ativação
    // gasta o pior C já visto, ao mesmo tempo que todas as outras).
    public static double utilizacaoTotal() {
        double u = 0;
        for (Tarefa t : TODAS) {
            u += t.utilizacao();
        }
        return u;
    }

    public static double utilizacaoTotalP99() {
        double u = 0;
        for (Tarefa t : TODAS) {
            u += t.utilizacaoP99();
        }
        return u;
    }
}
