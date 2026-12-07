package br.ufu.sctr.controle;

import br.ufu.sctr.rede.GerenciadorComandos;
import br.ufu.sctr.rede.GerenciadorParametros;
import br.ufu.sctr.rede.ServidorTcp;
import br.ufu.sctr.tempo.Prioridades;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

// Máquina de estados do supervisório (TR-03, seção 2.4):
// Parado -> Abrindo porta -> Monitorando -> Encerrando -> Parado.
// Abrir e fechar a porta roda numa thread própria, nunca na EDT.
public class Controlador {

    private static final Logger LOG = Logger.getLogger(Controlador.class.getName());

    public enum Estado {
        PARADO("Parado"),
        ABRINDO("Abrindo porta 5300"),
        MONITORANDO("Monitorando (porta 5300)"),
        ENCERRANDO("Encerrando");

        public final String texto;

        Estado(String texto) {
            this.texto = texto;
        }
    }

    private final ServidorTcp servidor;
    private final GerenciadorComandos comandos;
    private final GerenciadorParametros parametros;
    private final AtomicReference<Estado> estado = new AtomicReference<>(Estado.PARADO);
    private final AtomicReference<String> aviso = new AtomicReference<>();

    public Controlador(ServidorTcp servidor, GerenciadorComandos comandos, GerenciadorParametros parametros) {
        this.servidor = servidor;
        this.comandos = comandos;
        this.parametros = parametros;
    }

    public Estado estado() {
        return estado.get();
    }

    // A tela mostra o aviso uma vez e ele some.
    public String pegarAviso() {
        return aviso.getAndSet(null);
    }

    // Botão Iniciar. Só vale a partir de Parado.
    public void iniciar() {
        if (!estado.compareAndSet(Estado.PARADO, Estado.ABRINDO)) {
            return;
        }
        rodar("iniciar", () -> {
            try {
                servidor.iniciar();
                comandos.iniciar();
                estado.set(Estado.MONITORANDO);
            } catch (IOException e) {
                String msg = "Não foi possível abrir a porta 5300: " + e.getMessage();
                LOG.severe(msg);
                aviso.set(msg);
                estado.set(Estado.PARADO);
            }
        });
    }

    // Botão Parar. Só vale a partir de Monitorando. Os dados na tela ficam como estavam.
    public void parar() {
        if (!estado.compareAndSet(Estado.MONITORANDO, Estado.ENCERRANDO)) {
            return;
        }
        rodar("parar", () -> {
            comandos.parar();   // fecha as conexões 5600 com as chaves
            parametros.parar(); // fecha as conexões 5100 com os MUs (reabrem no próximo Iniciar)
            servidor.parar();
            estado.set(Estado.PARADO);
            LOG.info("Monitoramento parado");
        });
    }

    private static void rodar(String nome, Runnable r) {
        Prioridades.thread(r, "controle-" + nome, Prioridades.CONTROLE).start();
    }
}
