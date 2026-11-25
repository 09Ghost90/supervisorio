package br.ufu.sctr.rede;

import br.ufu.sctr.pacote.LeitorPacote;
import br.ufu.sctr.pacote.Pacote;
import br.ufu.sctr.pacote.PacoteInvalidoException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.logging.Level;
import java.util.logging.Logger;

// Executado na thread de leitura: lê a conexão linha a linha (NDJSON) até ela fechar
// ou ficar 3 s em silêncio, e coloca cada pacote válido na fila.
public class ConexaoLeitura implements Runnable {

    private static final Logger LOG = Logger.getLogger(ConexaoLeitura.class.getName());

    // Contrato, seção 3: 3 s sem nenhum pacote = emissor perdido.
    private static final int TIMEOUT_MS = 3000;

    // Versão do contrato que este programa conhece (campo versao do cabeçalho).
    private static final int VERSAO_SUPORTADA = 1;

    private final Socket socket;
    private final LeitorPacote leitor;
    private final BlockingQueue<Pacote> fila;
    private final ContadorErros erros;
    private final Runnable aoFechar;

    public ConexaoLeitura(Socket socket, LeitorPacote leitor, BlockingQueue<Pacote> fila,
                          ContadorErros erros, Runnable aoFechar) {
        this.socket = socket;
        this.leitor = leitor;
        this.fila = fila;
        this.erros = erros;
        this.aoFechar = aoFechar;
    }

    @Override
    public void run() {
        String quem = String.valueOf(socket.getRemoteSocketAddress());
        LOG.info("Conexão de leitura iniciada: " + quem);
        try (socket;
             BufferedReader entrada = new BufferedReader(
                     new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {

            socket.setTcpNoDelay(true);
            socket.setSoTimeout(TIMEOUT_MS);

            String linha;
            while ((linha = entrada.readLine()) != null) {
                if (!linha.isBlank()) {
                    tratarLinha(linha, quem);
                }
            }
            LOG.info("Desconectou: " + quem);
        } catch (SocketTimeoutException e) {
            LOG.info("Sem pacotes há 3 s, fechando: " + quem);
        } catch (IOException e) {
            LOG.info("Conexão encerrada: " + quem + " (" + e.getMessage() + ")");
        } finally {
            aoFechar.run();
        }
    }

    // Trata uma linha sem deixar nenhum erro escapar: um pacote ruim nunca derruba a thread (RNF04).
    private void tratarLinha(String linha, String quem) {
        try {
            Pacote pacote = leitor.ler(linha);

            if (pacote.cabecalho().versao() > VERSAO_SUPORTADA) {
                // Contrato, seção 8: processa o que conhece e registra aviso.
                LOG.warning("Pacote com versao " + pacote.cabecalho().versao() + " de " + quem
                        + "; suportada: " + VERSAO_SUPORTADA);
            }

            if (!fila.offer(pacote)) {
                long total = erros.somarFilaCheia();
                LOG.warning("Fila cheia, pacote descartado de " + quem + " (total " + total + ")");
            }
        } catch (PacoteInvalidoException e) {
            long total = erros.somarInvalido();
            LOG.warning("Pacote inválido #" + total + " de " + quem + ": " + e.getMessage()
                    + " | linha: " + resumir(linha));
        } catch (RuntimeException e) {
            // Erro inesperado (bug nosso): conta como inválido e segue para a próxima linha.
            long total = erros.somarInvalido();
            LOG.log(Level.SEVERE, "Erro inesperado #" + total + " ao tratar linha de " + quem
                    + " | linha: " + resumir(linha), e);
        }
    }

    // Corta linhas enormes para não lotar o log.
    private static String resumir(String linha) {
        return linha.length() <= 200 ? linha : linha.substring(0, 200) + "...";
    }
}
