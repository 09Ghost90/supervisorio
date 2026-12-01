package br.ufu.sctr.rede;

import br.ufu.sctr.modelo.RegistroEmissores;
import br.ufu.sctr.pacote.LeitorPacote;
import br.ufu.sctr.pacote.Pacote;
import br.ufu.sctr.pacote.PacoteInvalidoException;
import br.ufu.sctr.tempo.LogLimitado;
import br.ufu.sctr.tempo.Tarefas;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.logging.Level;
import java.util.logging.Logger;

// Executado na thread de leitura (tarefa τ1): lê a conexão linha a linha (NDJSON) até ela
// fechar ou ficar 3 s em silêncio. Para cada linha válida: confere seq (descarta duplicado),
// mede o relógio do emissor e coloca o pacote na fila certa (eventos ou medidas).
public class ConexaoLeitura implements Runnable {

    private static final Logger LOG = Logger.getLogger(ConexaoLeitura.class.getName());

    // Contrato, seção 3: 3 s sem nenhum pacote = emissor perdido.
    private static final int TIMEOUT_MS = 3000;

    // Um evento que não cabe na fila prioritária espera até isto (o TCP segura o emissor).
    private static final long ESPERA_EVENTO_MS = 100;

    // Versão do contrato que este programa conhece (campo versao do cabeçalho).
    private static final int VERSAO_SUPORTADA = 1;

    private final Socket socket;
    private final LeitorPacote leitor;
    private final FilaDupla fila;
    private final RegistroEmissores registro;
    private final ContadorErros erros;
    private final Runnable aoFechar;
    // No máximo 5 linhas de aviso por segundo por conexão (o resto é só contado).
    private final LogLimitado logAvisos = new LogLimitado(LOG, 5);

    public ConexaoLeitura(Socket socket, LeitorPacote leitor, FilaDupla fila, RegistroEmissores registro,
                          ContadorErros erros, Runnable aoFechar) {
        this.socket = socket;
        this.leitor = leitor;
        this.fila = fila;
        this.registro = registro;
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
                // Instante de chegada nos dois relógios, logo depois de a linha ficar completa.
                long recebidoNs = System.nanoTime();
                long recebidoEm = System.currentTimeMillis();
                if (!linha.isBlank()) {
                    tratarLinha(linha, recebidoEm, recebidoNs, quem);
                }
            }
            LOG.info("Desconectou: " + quem);
        } catch (SocketTimeoutException e) {
            LOG.info("Sem pacotes há 3 s, fechando: " + quem);
        } catch (IOException e) {
            LOG.info("Conexão encerrada: " + quem + " (" + e.getMessage() + ")");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            aoFechar.run();
        }
    }

    // Trata uma linha sem deixar nenhum erro escapar: um pacote ruim nunca derruba a thread (RNF04).
    // O tempo de execução de cada linha é o C da tarefa τ1.
    private void tratarLinha(String linha, long recebidoEm, long recebidoNs, String quem) throws InterruptedException {
        long t0 = Tarefas.LEITURA.inicio();
        String tipo = "inválido";
        try {
            Pacote pacote = leitor.ler(linha, recebidoEm, recebidoNs);
            tipo = pacote.cabecalho().tipo();

            if (pacote.cabecalho().versao() > VERSAO_SUPORTADA) {
                // Contrato, seção 8: processa o que conhece e registra aviso.
                logAvisos.registrar(Level.WARNING, () -> "Pacote com versao " + pacote.cabecalho().versao()
                        + " de " + quem + "; suportada: " + VERSAO_SUPORTADA);
            }

            if (!registro.registrar(pacote)) {
                return; // duplicado: processa uma única vez (Contrato, seção 8)
            }

            if (FilaDupla.ehAvisoResumivel(tipo) && fila.tamanhoEventos() >= fila.capacidadeEventos() / 2) {
                // Rajada de 104/1 (até ~1.000/s no pior caso do M4): com a fila prioritária já pela
                // metade, o aviso não entra, para não atrasar 101/x, 102/x e 103/2 atrás dele.
                // O total de ocorrências continua certo, porque chega no 104/2 seguinte.
                long total = erros.somarAviso104Resumido();
                logAvisos.registrar(Level.INFO, () -> "Fila de eventos pela metade: 104/1 resumido no 104/2 (total " + total + ")");
            } else if (FilaDupla.ehMedida(tipo)) {
                Pacote descartada = fila.colocarMedida(pacote);
                if (descartada != null) {
                    long total = erros.somarMedidaDescartada();
                    registro.contarDescarte(descartada.cabecalho());
                    logAvisos.registrar(Level.WARNING, () -> "Fila de medidas cheia: medida mais antiga descartada (total " + total + ")");
                }
            } else if (!fila.colocarEvento(pacote, ESPERA_EVENTO_MS)) {
                long total = erros.somarEventoDescartado();
                LOG.severe("Fila de EVENTOS cheia por " + ESPERA_EVENTO_MS + " ms: " + pacote.cabecalho().tipo()
                        + " de " + quem + " descartado (total " + total + ")");
            }
        } catch (PacoteInvalidoException e) {
            long total = erros.somarInvalido();
            logAvisos.registrar(Level.WARNING, () -> "Pacote inválido #" + total + " de " + quem + ": " + e.getMessage()
                    + " | linha: " + resumir(linha));
        } catch (RuntimeException e) {
            // Erro inesperado (bug nosso): conta como inválido e segue para a próxima linha.
            long total = erros.somarInvalido();
            LOG.log(Level.SEVERE, "Erro inesperado #" + total + " ao tratar linha de " + quem
                    + " | linha: " + resumir(linha), e);
        } finally {
            Tarefas.LEITURA.fim(t0, tipo);
        }
    }

    // Corta linhas enormes para não lotar o log.
    private static String resumir(String linha) {
        return linha.length() <= 200 ? linha : linha.substring(0, 200) + "...";
    }
}
