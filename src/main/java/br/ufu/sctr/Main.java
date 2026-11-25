package br.ufu.sctr;

import br.ufu.sctr.controle.Controlador;
import br.ufu.sctr.controle.Metricas;
import br.ufu.sctr.modelo.Modelo;
import br.ufu.sctr.modelo.OuvinteRespostas;
import br.ufu.sctr.modelo.ThreadModelo;
import br.ufu.sctr.pacote.LeitorPacote;
import br.ufu.sctr.pacote.Pacote;
import br.ufu.sctr.rede.ContadorErros;
import br.ufu.sctr.rede.GerenciadorComandos;
import br.ufu.sctr.rede.GerenciadorParametros;
import br.ufu.sctr.rede.ServidorTcp;
import br.ufu.sctr.tela.JanelaPrincipal;

import javax.swing.SwingUtilities;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

// Uso: mvn -q compile exec:java -Dexec.mainClass=br.ufu.sctr.Main [-Dexec.args=--iniciar]
// Host das chaves (porta 5600): -Dsctr.hostChaves=... (padrão localhost).
// Host dos MUs (porta 5100): -Dsctr.hostMU=... ou -Dsctr.hostMU.<idMU>=... (padrão localhost).
public class Main {

    private static final int PORTA = 5300;
    private static final int CAPACIDADE_FILA = 10_000;

    public static void main(String[] args) {
        ConfigLog.configurar();

        BlockingQueue<Pacote> fila = new ArrayBlockingQueue<>(CAPACIDADE_FILA);
        ContadorErros erros = new ContadorErros();
        Modelo modelo = new Modelo();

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

        Thread threadModelo = new Thread(new ThreadModelo(fila, modelo, erros), "modelo");
        threadModelo.setDaemon(true);
        threadModelo.start();

        ServidorTcp servidor = new ServidorTcp(PORTA, new LeitorPacote(), fila, erros);
        Controlador controlador = new Controlador(servidor, comandos);
        Metricas metricas = new Metricas(fila::size);
        metricas.iniciar();

        // Toda criação e mudança de componente Swing acontece na thread da interface.
        SwingUtilities.invokeLater(() -> {
            JanelaPrincipal janela = new JanelaPrincipal(modelo, erros, fila, controlador, comandos, parametros, metricas);
            janela.setVisible(true);
            janela.iniciarAtualizacao();
        });

        // O programa abre em Parado (TR-03). --iniciar já começa monitorando (útil nos testes).
        if (Arrays.asList(args).contains("--iniciar")) {
            controlador.iniciar();
        }
    }
}
