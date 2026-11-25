package br.ufu.sctr.modelo;

import br.ufu.sctr.pacote.Pacote;
import br.ufu.sctr.pacote.PacoteInvalidoException;
import br.ufu.sctr.rede.ContadorErros;

import java.util.concurrent.BlockingQueue;
import java.util.logging.Level;
import java.util.logging.Logger;

// A única thread que altera o modelo: tira pacotes da fila e aplica um por vez.
public class ThreadModelo implements Runnable {

    private static final Logger LOG = Logger.getLogger(ThreadModelo.class.getName());

    private final BlockingQueue<Pacote> fila;
    private final Modelo modelo;
    private final ContadorErros erros;

    public ThreadModelo(BlockingQueue<Pacote> fila, Modelo modelo, ContadorErros erros) {
        this.fila = fila;
        this.modelo = modelo;
        this.erros = erros;
    }

    @Override
    public void run() {
        while (!Thread.currentThread().isInterrupted()) {
            Pacote p;
            try {
                p = fila.take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            try {
                modelo.aplicar(p);
            } catch (PacoteInvalidoException e) {
                long total = erros.somarInvalido();
                LOG.warning("Pacote inválido #" + total + " (" + p.cabecalho().tipo() + " de "
                        + p.cabecalho().modulo() + ":" + p.cabecalho().idOrigem() + "): " + e.getMessage());
            } catch (RuntimeException e) {
                long total = erros.somarInvalido();
                LOG.log(Level.SEVERE, "Erro inesperado #" + total + " ao aplicar " + p.cabecalho(), e);
            }
        }
        LOG.info("Thread do modelo encerrada");
    }
}
