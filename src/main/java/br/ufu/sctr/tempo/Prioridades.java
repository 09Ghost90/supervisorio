package br.ufu.sctr.tempo;

// Prioridades das threads (1 = mínima, 10 = máxima), seguindo a ordem "deadline monotônica":
// quanto menor o prazo da tarefa, maior a prioridade. O watchdog é a exceção: fica acima de todas,
// porque precisa rodar justamente quando alguma outra tarefa travou ou está monopolizando a CPU.
//
// Atenção (vai no relatório): no Linux a JVM IGNORA estas prioridades por padrão.
// Elas só viram valores de "nice" com -XX:ThreadPriorityPolicy=1, e aumentar a prioridade exige root.
// Por isso a garantia de tempo real deste módulo vem do desenho (fila de eventos na frente,
// fila de medidas limitada, EDT leve, nada bloqueante na thread da tela), e as prioridades
// documentam a intenção e passam a valer se o programa rodar com a política ligada.
public final class Prioridades {

    // TODAS AS THREADS SÃO CRIADAS AQUI:
    // GANHAM: NOME E PRIORIDADE

    public static final int WATCHDOG = Thread.MAX_PRIORITY;        // 10: supervisão (T = 500 ms)
    public static final int LEITURA = Thread.MAX_PRIORITY - 1;     // 9: D = 1 ms (chegadas a cada 1 ms) // UMA CRIADA POR CONEXÃO
    public static final int MODELO = Thread.MAX_PRIORITY - 1;      // 9: D = 1 ms (precisa acompanhar a leitura)
    public static final int COMANDOS = Thread.MAX_PRIORITY - 2;    // 8: D = 50 ms, tarefa firm (comando manual)
    public static final int CLIENTES = Thread.MAX_PRIORITY - 2;    // 8: heartbeat e reconexão das portas 5600/5100
    public static final int TELA = Thread.NORM_PRIORITY;           // 5: EDT do Swing, T = D = 50 ms (soft)
    public static final int CONTROLE = Thread.NORM_PRIORITY;       // 5: abrir/fechar a porta (Iniciar/Parar)
    public static final int METRICAS = Thread.MIN_PRIORITY + 1;    // 2: medição e relatório
    public static final int LOG = Thread.MIN_PRIORITY;             // 1: escrita do log em disco

    private Prioridades() {
    }

    // Cria uma thread daemon com nome e prioridade (atalho usado no programa todo).
    public static Thread thread(Runnable r, String nome, int prioridade) {
        Thread t = new Thread(r, nome);
        t.setDaemon(true);
        t.setPriority(prioridade);
        return t;
    }
}
