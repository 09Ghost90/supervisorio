package br.ufu.sctr.modelo;

import br.ufu.sctr.pacote.Pacote;
import br.ufu.sctr.pacote.PacoteInvalidoException;
import br.ufu.sctr.rede.ContadorErros;
import br.ufu.sctr.rede.FilaDupla;
import br.ufu.sctr.tempo.Latencias;
import br.ufu.sctr.tempo.LogLimitado;
import br.ufu.sctr.tempo.Tarefas;
import br.ufu.sctr.tempo.Watchdog;

import java.util.logging.Level;
import java.util.logging.Logger;

// A única thread que altera o modelo (tarefa τ2): tira pacotes da fila dupla (eventos primeiro)
// e aplica um por vez.
//  - Bate o coração do watchdog a cada volta, mesmo sem pacotes (acorda no máximo a cada 200 ms).
//  - Mede a espera de cada pacote na fila (por fila) e o tempo de execução de aplicar().
//  - Erro grave (Error, ex.: falta de memória) não é engolido: registra e deixa a thread morrer;
//    o watchdog percebe, mostra DADOS CONGELADOS e cria uma thread nova.
public class ThreadModelo implements Runnable {

    private static final Logger LOG = Logger.getLogger(ThreadModelo.class.getName());
    private static final long ESPERA_MAX_MS = 200;

    // Só para testar o watchdog na apresentação: -Dsctr.teste.falha=travar ou =morrer
    // provoca a falha uma vez, 15 s depois do início. Sem a propriedade, nada acontece.
    private static final String FALHA_TESTE = System.getProperty("sctr.teste.falha", "");
    private static final long FALHA_EM_NS = System.nanoTime() + 15_000_000_000L;
    private static volatile boolean falhaFeita = false;

    private final FilaDupla fila;
    private final Modelo modelo;
    private final ContadorErros erros;
    private final Watchdog watchdog;
    private final LogLimitado logInvalidos = new LogLimitado(LOG, 5);

    public ThreadModelo(FilaDupla fila, Modelo modelo, ContadorErros erros, Watchdog watchdog) {
        this.fila = fila;
        this.modelo = modelo;
        this.erros = erros;
        this.watchdog = watchdog;
    }

    @Override
    public void run() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                watchdog.batimentoModelo();
                simularFalhaSePedido();
                Pacote p;
                try {
                    p = fila.tirar(ESPERA_MAX_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
                if (p != null) {
                    processar(p);
                }
            }
            LOG.info("Thread do modelo encerrada");
        } catch (Error e) {
            LOG.log(Level.SEVERE, "Thread do modelo MORREU (o watchdog vai reiniciar)", e);
            throw e;
        }
    }

    private void processar(Pacote p) {
        long t0 = Tarefas.MODELO.inicio();
        // Espera na fila = chegada no socket até agora (inclui o tempo da leitura, alguns us).
        (FilaDupla.ehMedida(p.cabecalho().tipo()) ? Latencias.ESPERA_MEDIDAS : Latencias.ESPERA_EVENTOS)
                .registrarNs(t0 - p.recebidoNs());
        try {
            modelo.aplicar(p);
        } catch (PacoteInvalidoException e) {
            long total = erros.somarInvalido();
            logInvalidos.registrar(Level.WARNING, () -> "Pacote inválido #" + total + " (" + p.cabecalho().tipo() + " de "
                    + p.cabecalho().modulo() + ":" + p.cabecalho().idOrigem() + "): " + e.getMessage());
        } catch (RuntimeException e) {
            long total = erros.somarInvalido();
            LOG.log(Level.SEVERE, "Erro inesperado #" + total + " ao aplicar " + p.cabecalho(), e);
        } finally {
            Tarefas.MODELO.fim(t0, p.cabecalho().tipo());
        }
    }

    private static void simularFalhaSePedido() {
        if (FALHA_TESTE.isEmpty() || falhaFeita || System.nanoTime() < FALHA_EM_NS) {
            return;
        }
        falhaFeita = true;
        if (FALHA_TESTE.equals("travar")) {
            LOG.warning("TESTE: travando a thread do modelo por 3 s");
            try {
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        } else if (FALHA_TESTE.equals("morrer")) {
            LOG.warning("TESTE: matando a thread do modelo");
            throw new Error("falha simulada (sctr.teste.falha=morrer)");
        }
    }
}
