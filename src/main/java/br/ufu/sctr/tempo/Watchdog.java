package br.ufu.sctr.tempo;

import br.ufu.sctr.rede.FilaDupla;

import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Logger;

// Watchdog interno do Módulo 3 (antes o TR-03 dizia "sem watchdog").
//
// Problema que resolve: se a thread do modelo morrer ou travar, ou se a tela (EDT) travar,
// a tela continua mostrando os últimos valores como se fossem atuais. Para um operador isso
// é pior do que tela vazia. Então:
//  - a thread do modelo "bate" (batimentoModelo) a cada volta do laço, mesmo sem pacotes
//    (ela acorda pelo menos a cada 200 ms);
//  - o tique da tela bate (batimentoTela) a cada 50 ms;
//  - este watchdog roda a cada 500 ms, na prioridade mais alta, e confere:
//      modelo sem bater há mais de 1 s          -> DADOS CONGELADOS (faixa vermelha na tela)
//      thread do modelo morta                   -> DADOS CONGELADOS e reinicia a thread (até 5 vezes)
//      tela sem tique há mais de 200 ms         -> registra no log, com a pilha da EDT para diagnóstico
public class Watchdog {

    private static final Logger LOG = Logger.getLogger(Watchdog.class.getName());

    public static final long PERIODO_MS = 500;
    public static final long LIMITE_MODELO_MS = 1000;
    public static final long LIMITE_TELA_MS = 200;
    public static final int MAX_REINICIOS = 5;

    public enum Situacao { OK, MODELO_TRAVADO, MODELO_PAROU }

    private final FilaDupla fila;
    private volatile long batimentoModeloNs = System.nanoTime();
    private volatile long batimentoTelaNs = 0;   // 0 = a tela ainda não deu o primeiro tique

    private volatile Situacao situacao = Situacao.OK;
    private volatile String motivo = "";
    private volatile long desdeMs = 0;
    private volatile int reinicios = 0;
    private volatile long piorTravaTelaMs = 0;
    private volatile long travasTela = 0;
    private boolean telaTravada = false;
    private long travaAtualMs = 0;

    private Supplier<Thread> criarModelo;
    private volatile Thread threadModelo;

    public Watchdog(FilaDupla fila) {
        this.fila = fila;
    }

    // Recebe a "fábrica" da thread do modelo e já cria a primeira.
    public void supervisionar(Supplier<Thread> criarModelo) {
        this.criarModelo = criarModelo;
        batimentoModeloNs = System.nanoTime();
        threadModelo = criarModelo.get();
    }

    public void iniciar() {
        ScheduledExecutorService s = Executors.newSingleThreadScheduledExecutor(
                r -> Prioridades.thread(r, "watchdog", Prioridades.WATCHDOG));
        s.scheduleAtFixedRate(this::verificar, PERIODO_MS, PERIODO_MS, TimeUnit.MILLISECONDS);
    }

    public void batimentoModelo() {
        batimentoModeloNs = System.nanoTime();
    }

    public void batimentoTela() {
        batimentoTelaNs = System.nanoTime();
    }

    private void verificar() {
        long t0 = Tarefas.WATCHDOG.inicio();
        try {
            verificarModelo();
            verificarTela();
        } finally {
            Tarefas.WATCHDOG.fim(t0);
        }
    }

    private void verificarModelo() {
        long agora = System.nanoTime();
        long semBaterMs = (agora - batimentoModeloNs) / 1_000_000;
        Thread t = threadModelo;
        String filas = " (fila: " + fila.tamanhoEventos() + " eventos, " + fila.tamanhoMedidas() + " medidas)";

        if (t != null && !t.isAlive()) {
            mudar(Situacao.MODELO_PAROU, "a thread do modelo parou" + filas);
            if (reinicios < MAX_REINICIOS) {
                reinicios++;
                LOG.severe("Watchdog: reiniciando a thread do modelo (" + reinicios + "/" + MAX_REINICIOS + ")");
                batimentoModeloNs = System.nanoTime();
                threadModelo = criarModelo.get();
            }
        } else if (semBaterMs > LIMITE_MODELO_MS) {
            mudar(Situacao.MODELO_TRAVADO, "modelo sem atividade há " + semBaterMs + " ms" + filas);
        } else {
            mudar(Situacao.OK, "");
        }
    }

    private void mudar(Situacao nova, String novoMotivo) {
        if (nova != situacao) {
            if (nova == Situacao.OK) {
                LOG.warning("Watchdog: modelo voltou ao normal");
            } else {
                LOG.severe("Watchdog: DADOS CONGELADOS - " + novoMotivo);
                desdeMs = System.currentTimeMillis();
            }
            situacao = nova;
        }
        motivo = novoMotivo;
    }

    // A EDT travada não consegue desenhar aviso nenhum; então aqui só registramos (com a pilha
    // da EDT, para achar o culpado) e guardamos o pior caso para a tela mostrar quando voltar.
    private void verificarTela() {
        if (batimentoTelaNs == 0) {
            return; // janela ainda sendo criada: não é trava
        }
        long semTiqueMs = (System.nanoTime() - batimentoTelaNs) / 1_000_000;
        if (semTiqueMs > LIMITE_TELA_MS) {
            travaAtualMs = Math.max(travaAtualMs, semTiqueMs);
            if (!telaTravada) {
                telaTravada = true;
                travasTela++;
                LOG.severe("Watchdog: tela sem tique há " + semTiqueMs + " ms. Pilha da EDT: " + pilhaEdt());
            }
        } else if (telaTravada) {
            telaTravada = false;
            piorTravaTelaMs = Math.max(piorTravaTelaMs, travaAtualMs);
            LOG.warning("Watchdog: tela voltou depois de ~" + travaAtualMs + " ms sem tique");
            travaAtualMs = 0;
        }
    }

    private static String pilhaEdt() {
        for (var e : Thread.getAllStackTraces().entrySet()) {
            if (e.getKey().getName().startsWith("AWT-EventQueue")) {
                return Arrays.toString(Arrays.copyOf(e.getValue(), Math.min(8, e.getValue().length)));
            }
        }
        return "(EDT não encontrada)";
    }

    public Situacao situacao() { return situacao; }
    public String motivo() { return motivo; }
    public long desdeMs() { return desdeMs; }
    public int reinicios() { return reinicios; }
    public long piorTravaTelaMs() { return piorTravaTelaMs; }
    public long travasTela() { return travasTela; }
}
