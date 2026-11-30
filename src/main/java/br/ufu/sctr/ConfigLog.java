package br.ufu.sctr;

import br.ufu.sctr.tempo.Prioridades;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.ConsoleHandler;
import java.util.logging.FileHandler;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

// Configura o log do programa: console + arquivo em logs/, com rotação para não encher o disco.
//
// Tempo real: o FileHandler do Java escreve no disco de forma SÍNCRONA, dentro da thread que
// chamou o log. Uma escrita lenta (disco ocupado) travaria a thread de leitura ou do modelo.
// Por isso o log passa por um handler ASSÍNCRONO: quem loga só coloca o registro numa fila
// (custo de microssegundos) e uma thread de prioridade mínima escreve no console e no arquivo.
// Se a fila do log lotar, o registro é descartado e contado (o log nunca atrasa o sistema).
public final class ConfigLog {

    private static final String PASTA = "logs";
    private static final int TAMANHO_MAX_BYTES = 5 * 1024 * 1024;
    private static final int QUANTIDADE_ARQUIVOS = 3;

    private ConfigLog() {
    }

    public static void configurar() {
        // Uma linha por registro: data hora.ms NÍVEL [origem] mensagem
        System.setProperty("java.util.logging.SimpleFormatter.format", "%1$tF %1$tT.%1$tL %4$s [%3$s] %5$s%6$s%n");

        Logger raiz = Logger.getLogger("");
        for (Handler h : raiz.getHandlers()) {
            raiz.removeHandler(h);
        }
        HandlerAssincrono assincrono = new HandlerAssincrono();
        ConsoleHandler console = new ConsoleHandler();
        console.setFormatter(new SimpleFormatter());
        assincrono.adicionar(console);
        try {
            Files.createDirectories(Path.of(PASTA));
            FileHandler arquivo = new FileHandler(PASTA + "/supervisorio-%g.log", TAMANHO_MAX_BYTES, QUANTIDADE_ARQUIVOS, true);
            arquivo.setFormatter(new SimpleFormatter());
            arquivo.setLevel(Level.INFO);
            assincrono.adicionar(arquivo);
        } catch (IOException e) {
            System.err.println("Não foi possível criar o arquivo de log, seguindo só no console: " + e.getMessage());
        }
        raiz.addHandler(assincrono);
    }

    // Handler que só enfileira; a escrita de verdade acontece na thread "log".
    static final class HandlerAssincrono extends Handler {
        private final BlockingQueue<LogRecord> fila = new ArrayBlockingQueue<>(10_000);
        private final java.util.List<Handler> destinos = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final AtomicLong descartados = new AtomicLong();

        HandlerAssincrono() {
            Thread t = Prioridades.thread(this::escrever, "log", Prioridades.LOG);
            t.start();
            Runtime.getRuntime().addShutdownHook(new Thread(this::esvaziar, "log-final"));
        }

        void adicionar(Handler h) {
            destinos.add(h);
        }

        @Override
        public void publish(LogRecord r) {
            if (!isLoggable(r)) {
                return;
            }
            if (!fila.offer(r)) {
                descartados.incrementAndGet();
            }
        }

        private void escrever() {
            while (true) {
                try {
                    LogRecord r = fila.take();
                    long d = descartados.getAndSet(0);
                    if (d > 0) {
                        entregar(new LogRecord(Level.WARNING, d + " registros de log descartados (fila do log cheia)"));
                    }
                    entregar(r);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }

        private void entregar(LogRecord r) {
            for (Handler h : destinos) {
                h.publish(r);
            }
        }

        // Ao fechar o programa, escreve o que ainda estiver na fila.
        private void esvaziar() {
            LogRecord r;
            while ((r = fila.poll()) != null) {
                entregar(r);
            }
            flush();
        }

        @Override
        public void flush() {
            for (Handler h : destinos) {
                h.flush();
            }
        }

        @Override
        public void close() {
            esvaziar();
            for (Handler h : destinos) {
                h.close();
            }
        }
    }
}
