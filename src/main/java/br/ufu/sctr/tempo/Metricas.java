package br.ufu.sctr.controle;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

// Medidas para a etapa 12: atraso até a tela (RNF01), fila (RNF02) e memória (RNF03).
// A cada 10 s grava uma linha no log e zera o período.
public class Metricas {

    private static final Logger LOG = Logger.getLogger(Metricas.class.getName());
    private static final long LIMITE_MS = 200;

    private long piorMs = 0;
    private long somaMs = 0;
    private long amostras = 0;
    private long acimaDoLimite = 0;
    private int maiorFila = 0;

    private final IntSupplier tamanhoFila;

    public Metricas(IntSupplier tamanhoFila) {
        this.tamanhoFila = tamanhoFila;
    }

    public void iniciar() {
        ScheduledExecutorService s = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "metricas");
            t.setDaemon(true);
            return t;
        });
        s.scheduleAtFixedRate(this::amostrarFila, 100, 100, TimeUnit.MILLISECONDS);
        s.scheduleAtFixedRate(this::registrar, 10, 10, TimeUnit.SECONDS);
    }

    // Chamado pela tela depois de redesenhar, com o atraso do pacote mais antigo do tique.
    public synchronized void atraso(long ms) {
        piorMs = Math.max(piorMs, ms);
        somaMs += ms;
        amostras++;
        if (ms > LIMITE_MS) {
            acimaDoLimite++;
        }
    }

    private synchronized void amostrarFila() {
        maiorFila = Math.max(maiorFila, tamanhoFila.getAsInt());
    }

    private synchronized void registrar() {
        Runtime rt = Runtime.getRuntime();
        long usadaMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        LOG.info(String.format("METRICAS atraso pior=%d ms media=%.1f ms acima de %d ms=%d | maior fila=%d | memoria=%d MB",
                piorMs, amostras == 0 ? 0.0 : (double) somaMs / amostras, LIMITE_MS, acimaDoLimite,
                maiorFila, usadaMb));
        piorMs = 0;
        somaMs = 0;
        amostras = 0;
        acimaDoLimite = 0;
        maiorFila = 0;
    }
}
