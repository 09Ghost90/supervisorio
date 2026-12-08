package br.ufu.sctr.rede;

import br.ufu.sctr.tempo.Prioridades;
import br.ufu.sctr.tempo.Tarefas;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.logging.Logger;

// Conexão persistente do Módulo 3 como CLIENTE (porta 5600 de uma chave, ou 5100 de um MU).
// Regras do contrato (seção 3): conexão aberta uma vez e reutilizada, TCP_NODELAY,
// heartbeat 1/1 a cada 1 s e nova tentativa de conexão a cada 500 ms.
public class ConexaoCliente implements Runnable {

    private static final Logger LOG = Logger.getLogger(ConexaoCliente.class.getName());

    private static final int RECONEXAO_MS = 500;
    private static final int HEARTBEAT_MS = 1000;

    private final String host;
    private final int porta;
    private final String nome;

    private Socket socket;
    private Writer saida;
    private long seq = 0;            // seq próprio desta conexão: o receptor vê a sequência sem lacunas
    private long ultimoEnvioNs = 0;   // nanoTime: intervalo do heartbeat não salta com o NTP

    private volatile boolean ativa = true;
    private volatile boolean conectada = false;
    private Thread thread;

    public ConexaoCliente(String host, int porta, String nome) {
        this.host = host;
        this.porta = porta;
        this.nome = nome;
    }

    public void iniciar() {
        thread = Prioridades.thread(this, nome, Prioridades.CLIENTES);
        thread.start();
    }

    public void parar() {
        ativa = false;
        if (thread != null) {
            thread.interrupt();
        }
        fechar();
    }

    public boolean conectada() {
        return conectada;
    }

    public String host() {
        return host;
    }

    @Override
    public void run() {
        while (ativa) {
            if (!conectada) {
                conectar();
            } else if (System.nanoTime() - ultimoEnvioNs >= HEARTBEAT_MS * 1_000_000L) {
                long t0 = Tarefas.HEARTBEAT.inicio();
                enviar("1/1", n -> n.put("intervaloMs", HEARTBEAT_MS));
                Tarefas.HEARTBEAT.fim(t0);
            }
            try {
                Thread.sleep(conectada ? 100 : RECONEXAO_MS);
            } catch (InterruptedException e) {
                break;
            }
        }
        fechar();
    }

    private void conectar() {
        if (host == null || host.isBlank()) {
            return; // sem IP configurado: espera o operador informar em "Conexões"
        }
        try {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(host, porta), RECONEXAO_MS);
            s.setTcpNoDelay(true);
            synchronized (this) {
                socket = s;
                saida = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
                ultimoEnvioNs = System.nanoTime() - HEARTBEAT_MS * 1_000_000L; // manda o primeiro heartbeat logo
                conectada = true;
            }
            LOG.info(nome + ": conectado a " + host + ":" + porta);
        } catch (IOException e) {
            LOG.fine(nome + ": sem conexão com " + host + ":" + porta + " (" + e.getMessage() + ")");
        }
    }

    // Envia um pacote. O cabeçalho é montado aqui; quem chama só preenche o corpo.
    // Devolve false se não estiver conectada ou se a escrita falhar.
    public synchronized boolean enviar(String tipo, Consumer<ObjectNode> corpo) {
        if (!conectada) {
            return false;
        }
        ObjectNode pacote = Envio.cabecalho(tipo, ++seq);
        corpo.accept(pacote);
        try {
            saida.write(Envio.linha(pacote));
            saida.flush();
            ultimoEnvioNs = System.nanoTime();
            return true;
        } catch (IOException e) {
            LOG.warning(nome + ": falha ao enviar " + tipo + " (" + e.getMessage() + "), reconectando");
            fechar();
            return false;
        }
    }

    private synchronized void fechar() {
        conectada = false;
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException ignorada) {
        }
        socket = null;
        saida = null;
    }
}
