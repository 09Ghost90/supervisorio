package br.ufu.sctr.rede;

import br.ufu.sctr.pacote.LeitorPacote;
import br.ufu.sctr.pacote.Pacote;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

// Servidor TCP do supervisório: aceita conexões e cria uma thread de leitura para cada uma.
public class ServidorTcp {

    private static final Logger LOG = Logger.getLogger(ServidorTcp.class.getName());

    private final int porta;
    private final LeitorPacote leitor;
    private final BlockingQueue<Pacote> fila;
    private final ContadorErros erros;

    // Conexões abertas, para poder fechar todas ao parar.
    private final Set<Socket> conexoes = ConcurrentHashMap.newKeySet();

    private ServerSocket serverSocket;
    private Thread threadAceite;

    public ServidorTcp(int porta, LeitorPacote leitor, BlockingQueue<Pacote> fila, ContadorErros erros) {
        this.porta = porta;
        this.leitor = leitor;
        this.fila = fila;
        this.erros = erros;
    }

    // Abre a porta e começa a aceitar conexões. Lança IOException se a porta estiver ocupada.
    public void iniciar() throws IOException {
        serverSocket = new ServerSocket(porta);
        threadAceite = new Thread(this::aceitarConexoes, "aceite-" + porta);
        threadAceite.setDaemon(true);
        threadAceite.start();
        LOG.info("Servidor ouvindo na porta " + porta);
    }

    private void aceitarConexoes() {
        while (!serverSocket.isClosed()) {
            try {
                Socket socket = serverSocket.accept();
                conexoes.add(socket);
                ConexaoLeitura conexao = new ConexaoLeitura(socket, leitor, fila, erros, () -> conexoes.remove(socket));
                Thread t = new Thread(conexao, "leitura-" + socket.getRemoteSocketAddress());
                t.setDaemon(true);
                t.start();
            } catch (SocketException e) {
                // serverSocket fechado por parar(): sai do laço
            } catch (IOException e) {
                LOG.warning("Erro ao aceitar conexão: " + e.getMessage());
            }
        }
    }

    // Fecha a porta e todas as conexões; as threads de leitura terminam sozinhas.
    public void parar() {
        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
        } catch (IOException ignorada) {
        }
        for (Socket s : conexoes) {
            try {
                s.close();
            } catch (IOException ignorada) {
            }
        }
        conexoes.clear();
    }

    public int quantidadeConexoes() {
        return conexoes.size();
    }
}
