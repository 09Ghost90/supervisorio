package br.ufu.sctr;

import br.ufu.sctr.controle.Controlador;
import br.ufu.sctr.modelo.Modelo;
import br.ufu.sctr.modelo.OuvinteRespostas;
import br.ufu.sctr.modelo.RegistroEmissores;
import br.ufu.sctr.modelo.ThreadModelo;
import br.ufu.sctr.pacote.LeitorPacote;
import br.ufu.sctr.rede.ContadorErros;
import br.ufu.sctr.rede.FilaDupla;
import br.ufu.sctr.rede.GerenciadorComandos;
import br.ufu.sctr.rede.GerenciadorParametros;
import br.ufu.sctr.rede.ServidorTcp;
import br.ufu.sctr.tela.JanelaPrincipal;
import br.ufu.sctr.tempo.Metricas;
import br.ufu.sctr.tempo.MonitorGc;
import br.ufu.sctr.tempo.Prioridades;
import br.ufu.sctr.tempo.Watchdog;

import javax.swing.SwingUtilities;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

// Uso: make run (Maven) ou make run-rt (java direto, com as opções de tempo real da JVM).
// Host das chaves (porta 5600): -Dsctr.hostChaves=... (padrão localhost).
// Host dos MUs (porta 5100): -Dsctr.hostMU=... ou -Dsctr.hostMU.<idMU>=... (padrão localhost).
// Os dois podem ser trocados com o programa rodando no botão "Conexões…"; vazio = sem IP.
// Só para testes: -Dsctr.teste.comandos=<ms> manda ABRIR/FECHAR alternados às chaves conectadas
// a cada <ms> (mede o tempo de resposta do comando sob carga); -Dsctr.teste.falha=travar|morrer;
// -Dsctr.teste.parametros=<idMU> manda um 100/11 a esse MU.
public class Main {

    private static final Logger LOG = Logger.getLogger(Main.class.getName());
    private static final int PORTA = 5300;

    public static void main(String[] args) {
        ConfigLog.configurar();
        MonitorGc.iniciar();

        RegistroEmissores registro = new RegistroEmissores();
        FilaDupla fila = new FilaDupla(FilaDupla.CAPACIDADE_EVENTOS, FilaDupla.CAPACIDADE_MEDIDAS);
        ContadorErros erros = new ContadorErros();
        Modelo modelo = new Modelo(registro);

        GerenciadorComandos comandos = new GerenciadorComandos(System.getProperty("sctr.hostChaves", "localhost"));
        GerenciadorParametros parametros = new GerenciadorParametros();
        modelo.setOuvinte(new OuvinteRespostas() {
            @Override
            public void respostaChave(int idChave, String idComando, String resultado) {
                comandos.confirmar(idChave, idComando, resultado);
            }

            @Override
            public void respostaMU(int idMU, int idRequisicao, boolean aceito, String motivo) {
                parametros.confirmar(idMU, idRequisicao, aceito, motivo);
            }
        });

        // A thread do modelo é criada pelo watchdog, que a recria se ela morrer.
        Watchdog watchdog = new Watchdog(fila);
        watchdog.supervisionar(() -> {
            Thread t = Prioridades.thread(new ThreadModelo(fila, modelo, erros, watchdog), "modelo", Prioridades.MODELO);
            t.start();
            return t;
        });
        watchdog.iniciar();

        ServidorTcp servidor = new ServidorTcp(PORTA, new LeitorPacote(), fila, registro, erros);
        Controlador controlador = new Controlador(servidor, comandos, parametros);
        Metricas metricas = new Metricas(fila, registro, erros, watchdog);
        metricas.iniciar();
        // Ao fechar o programa, grava o relatório final de tempo real (logs/tempo-real.md).
        Runtime.getRuntime().addShutdownHook(new Thread(metricas::gravarRelatorio, "relatorio-final"));

        // Toda criação e mudança de componente Swing acontece na thread da interface (EDT).
        SwingUtilities.invokeLater(() -> {
            Thread.currentThread().setPriority(Prioridades.TELA);
            JanelaPrincipal janela = new JanelaPrincipal(modelo, erros, fila, controlador, comandos, parametros,
                    metricas, watchdog);
            janela.setVisible(true);
            janela.iniciarAtualizacao();
        });

        // O programa abre em Parado (TR-03). --iniciar já começa monitorando (útil nos testes).
        if (Arrays.asList(args).contains("--iniciar")) {
            controlador.iniciar();
        }

        iniciarTesteDeComandos(comandos);
        iniciarTesteDeParametros(parametros);
    }

    // Só com -Dsctr.teste.parametros=<idMU>: 5 s depois de abrir, manda um 100/11 (intervaloEnvioMs = 100)
    // ao MU e registra no log a situação 1 s depois (ACEITO, RECUSADO ou SEM_RESPOSTA). Testa o RF08 sem
    // precisar clicar em "Parametrizar MU".
    private static void iniciarTesteDeParametros(GerenciadorParametros parametros) {
        int idMU = Integer.getInteger("sctr.teste.parametros", 0);
        if (idMU <= 0) {
            return;
        }
        LOG.warning("MODO DE TESTE: 100/11 automático ao MU " + idMU + " em 5 s");
        var agenda = Executors.newSingleThreadScheduledExecutor(r -> Prioridades.thread(r, "teste-parametros", Prioridades.CONTROLE));
        agenda.schedule(() -> {
            int id = parametros.enviar(idMU, "intervaloEnvioMs", 100);
            agenda.schedule(() -> {
                GerenciadorParametros.Requisicao r = parametros.requisicao(id);
                LOG.info("TESTE 100/11 ao MU " + idMU + ": " + (r == null ? "sem registro" : r.situacao()
                        + " após " + r.envios() + " envio(s)" + (r.motivo().isEmpty() ? "" : " (" + r.motivo() + ")")));
            }, 1, TimeUnit.SECONDS);
        }, 5, TimeUnit.SECONDS);
    }

    // Só com -Dsctr.teste.comandos=<ms>: alterna ABRIR/FECHAR nas chaves conectadas.
    private static void iniciarTesteDeComandos(GerenciadorComandos comandos) {
        long periodo = Long.getLong("sctr.teste.comandos", 0);
        if (periodo <= 0) {
            return;
        }
        LOG.warning("MODO DE TESTE: comando automático às chaves a cada " + periodo + " ms");
        AtomicBoolean abrir = new AtomicBoolean(true);
        Executors.newSingleThreadScheduledExecutor(r -> Prioridades.thread(r, "teste-comandos", Prioridades.CONTROLE))
                .scheduleAtFixedRate(() -> {
                    String acao = abrir.getAndSet(!abrir.get()) ? "ABRIR" : "FECHAR";
                    for (int id : comandos.chavesConhecidas()) {
                        if (comandos.conectada(id)) {
                            comandos.comandar(id, acao);
                        }
                    }
                }, periodo, periodo, TimeUnit.MILLISECONDS);
    }
}
