package br.ufu.sctr.rede;

import br.ufu.sctr.modelo.RegistroEmissores;
import br.ufu.sctr.pacote.LeitorPacote;
import br.ufu.sctr.tempo.Prioridades;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

// Servidor TCP do supervisório: aceita conexões e cria uma thread de leitura para cada uma.
public class ServidorTcp {

    private static final Logger LOG = Logger.getLogger(ServidorTcp.class.getName());

    private final int porta;
    private final LeitorPacote leitor;
    private final FilaDupla fila;
    private final RegistroEmissores registro;
    private final ContadorErros erros;

    // Conexões abertas, para poder fechar todas ao parar.
    private final Set<Socket> conexoes = ConcurrentHashMap.newKeySet();

    private volatile ServerSocket serverSocket;
    private Thread threadAceite;

    public ServidorTcp(int porta, LeitorPacote leitor, FilaDupla fila, RegistroEmissores registro, ContadorErros erros) {
        this.porta = porta;
        this.leitor = leitor;
        this.fila = fila;
        this.registro = registro;
        this.erros = erros;
    }

    // Abre a porta e começa a aceitar conexões. Lança IOException se a porta estiver ocupada.
    // Pode ser chamado de novo depois de parar() (botão Iniciar após Parar).
    public void iniciar() throws IOException {
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true); // permite reabrir a porta logo depois do Parar
        try {
            ss.bind(new InetSocketAddress(porta));
        } catch (IOException e) {
            ss.close();
            throw e;
        }
        serverSocket = ss;
        // A thread recebe o seu próprio ServerSocket: depois de um Parar + Iniciar, a thread
        // antiga não enxerga o socket novo e termina, em vez de aceitar conexões nele também.
        threadAceite = Prioridades.thread(() -> aceitarConexoes(ss), "aceite-" + porta, Prioridades.CONTROLE); // CRIA UMA THREAD POR CONEXÃO.
        threadAceite.start();
        LOG.info("Servidor ouvindo na porta " + porta);
    }

    private void aceitarConexoes(ServerSocket ss) {
        while (!ss.isClosed()) {
            try {
                Socket socket = ss.accept();
                conexoes.add(socket);
                ConexaoLeitura conexao = new ConexaoLeitura(socket, leitor, fila, registro, erros,
                        () -> conexoes.remove(socket));
                // Tarefa τ1: uma thread de leitura por conexão, prioridade alta (D = 1 ms).
                // THREAD POR CONEXÃO
                Prioridades.thread(conexao, "leitura-" + socket.getRemoteSocketAddress(), Prioridades.LEITURA).start();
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
