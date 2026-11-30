package br.ufu.sctr.tempo;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.atomic.AtomicLong;

// Uma tarefa do modelo de tarefas (TR-03): como é ativada, período ou intervalo mínimo,
// deadline e prioridade. Mede duas coisas em cada ativação:
//  - C (tempo de EXECUÇÃO): tempo de CPU gasto pela thread (ThreadMXBean), sem contar o tempo
//    em que ela ficou parada porque o sistema operacional deu a CPU a outra thread. É o C do
//    cálculo de utilização U = Σ C/T.
//  - R (tempo de RESPOSTA): tempo de relógio do início ao fim (System.nanoTime). Inclui as
//    preempções e interferências. É o que se compara com o deadline D.
//
// Uso:  long t0 = tarefa.inicio();  ...trabalho...  tarefa.fim(t0);
public final class Tarefa {

    public enum Ativacao { PERIODICA, ESPORADICA }

    private final String nome;
    private final Ativacao ativacao;
    private final double periodoMs;   // periódica: T; esporádica: intervalo mínimo entre chegadas de projeto
    private final double deadlineMs;
    private final int prioridade;
    private final String observacao;
    private final Estatistica execucao;   // C: tempo de CPU
    private final Estatistica resposta;   // R: tempo de relógio

    private static final ThreadMXBean CPU = ManagementFactory.getThreadMXBean();
    private static final boolean TEM_CPU = CPU.isCurrentThreadCpuTimeSupported();
    // Início em tempo de CPU, guardado por thread (várias threads de leitura usam a mesma tarefa).
    private final ThreadLocal<long[]> cpuInicio = ThreadLocal.withInitial(() -> new long[1]);

    private final AtomicLong ativacoesNoSegundo = new AtomicLong();
    private volatile long taxaMaxPorSegundo = 0;   // maior número de ativações em 1 s (medido)
    private volatile long taxaUltimoSegundo = 0;

    // Utilização REAL: CPU que a tarefa gastou de fato em cada segundo (soma dos C / 1 s).
    // Diferente de Cmáx/T, não supõe que toda ativação gaste o pior caso.
    private final AtomicLong cpuNsNoSegundo = new AtomicLong();
    private volatile double utilizacaoRealUltimo = 0;
    private volatile double utilizacaoRealMax = 0;

    // Ativação que deu o C máximo: o que ela tratava (ex.: tipo do pacote) e quando. Serve para
    // explicar os picos raros de C (código frio no interpretador, carga de classe, GC, log).
    private volatile long piorCNs = 0;
    private volatile String piorContexto = null;
    private volatile long piorQuandoMs = 0;

    public Tarefa(String nome, Ativacao ativacao, double periodoMs, double deadlineMs, int prioridade,
                  String observacao) {
        this.nome = nome;
        this.ativacao = ativacao;
        this.periodoMs = periodoMs;
        this.deadlineMs = deadlineMs;
        this.prioridade = prioridade;
        this.observacao = observacao;
        // Quase sempre em microssegundos: resolução de 1 us até 100 ms.
        this.execucao = new Estatistica(nome, deadlineMs, 100, 1);
        this.resposta = new Estatistica(nome, deadlineMs, 100, 1);
        if (!TEM_CPU) {
            System.err.println("Aviso: a JVM não mede tempo de CPU por thread; C = tempo de relógio.");
        }
    }

    public long inicio() {
        if (TEM_CPU) {
            cpuInicio.get()[0] = CPU.getCurrentThreadCpuTime();
        }
        return System.nanoTime();
    }

    public void fim(long inicioNs) {
        fim(inicioNs, null);
    }

    // contexto: o que esta ativação tratou (ex.: "99/2"); fica guardado se ela for o pior C.
    public void fim(long inicioNs, String contexto) {
        long r = System.nanoTime() - inicioNs;
        long c = TEM_CPU ? CPU.getCurrentThreadCpuTime() - cpuInicio.get()[0] : r;
        resposta.registrarNs(r);
        execucao.registrarNs(c);
        cpuNsNoSegundo.addAndGet(c);
        ativacoesNoSegundo.incrementAndGet();
        if (c > piorCNs && !Estatistica.aquecendo()) {
            piorCNs = c;
            piorContexto = contexto;
            piorQuandoMs = System.currentTimeMillis();
        }
    }

    // Chamado uma vez por segundo pela thread de métricas.
    void rolarSegundo() {
        long n = ativacoesNoSegundo.getAndSet(0);
        taxaUltimoSegundo = n;
        if (!Estatistica.aquecendo() && n > taxaMaxPorSegundo) {
            taxaMaxPorSegundo = n;
        }
        utilizacaoRealUltimo = cpuNsNoSegundo.getAndSet(0) / 1e9;
        if (!Estatistica.aquecendo() && utilizacaoRealUltimo > utilizacaoRealMax) {
            utilizacaoRealMax = utilizacaoRealUltimo;
        }
    }

    // Taxa de ativação usada na utilização: periódica = 1/T; esporádica = maior taxa medida em 1 s.
    public double taxaReferencia() {
        if (ativacao == Ativacao.PERIODICA) {
            return 1000.0 / periodoMs;
        }
        return taxaMaxPorSegundo;
    }

    // U_i = C_max * taxa (mesmo que C_max/T). Com C em us e taxa por segundo: C_us * taxa / 1e6.
    // É o pior caso: supõe que TODA ativação gasta o C máximo medido.
    public double utilizacao() {
        return execucao.acumulado().maxUs() * taxaReferencia() / 1_000_000.0;
    }

    // Mesma conta com o C p99 (WCET estatístico: 99% das ativações gastam no máximo isso).
    public double utilizacaoP99() {
        return execucao.acumulado().p99Us() * taxaReferencia() / 1_000_000.0;
    }

    // Maior utilização real medida num segundo (CPU gasta / 1 s), depois do aquecimento.
    public double utilizacaoReal() { return utilizacaoRealMax; }
    public double utilizacaoRealUltimo() { return utilizacaoRealUltimo; }
    public String piorContexto() { return piorContexto; }
    public long piorQuandoMs() { return piorQuandoMs; }

    public String nome() { return nome; }
    public Ativacao ativacao() { return ativacao; }
    public double periodoMs() { return periodoMs; }
    public double deadlineMs() { return deadlineMs; }
    public int prioridade() { return prioridade; }
    public String observacao() { return observacao; }
    public Estatistica execucao() { return execucao; }
    public Estatistica resposta() { return resposta; }
    public long taxaMaxPorSegundo() { return taxaMaxPorSegundo; }
    public long taxaUltimoSegundo() { return taxaUltimoSegundo; }
}
