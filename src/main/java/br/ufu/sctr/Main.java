package br.ufu.sctr;

import br.ufu.sctr.modelo.Modelo;
import br.ufu.sctr.modelo.ThreadModelo;
import br.ufu.sctr.pacote.LeitorPacote;
import br.ufu.sctr.pacote.Pacote;
import br.ufu.sctr.rede.ContadorErros;
import br.ufu.sctr.rede.ServidorTcp;
import br.ufu.sctr.tela.JanelaPrincipal;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.logging.Logger;

public class Main {

    private static final Logger LOG = Logger.getLogger(Main.class.getName());

    private static final int PORTA = 5300;
    private static final int CAPACIDADE_FILA = 10_000;

    public static void main(String[] args) {
        ConfigLog.configurar();

        BlockingQueue<Pacote> fila = new ArrayBlockingQueue<>(CAPACIDADE_FILA);
        ContadorErros erros = new ContadorErros();
        Modelo modelo = new Modelo();

        Thread threadModelo = new Thread(new ThreadModelo(fila, modelo, erros), "modelo");
        threadModelo.setDaemon(true);
        threadModelo.start();

        // Provisório: o servidor sobe junto com o programa. Na etapa 10 isso vai para o botão Iniciar.
        ServidorTcp servidor = new ServidorTcp(PORTA, new LeitorPacote(), fila, erros);
        String erroPorta = null;
        try {
            servidor.iniciar();
        } catch (IOException e) {
            erroPorta = "Não foi possível abrir a porta " + PORTA + ": " + e.getMessage();
            LOG.severe(erroPorta);
        }

        // Toda criação e mudança de componente Swing acontece na thread da interface.
        String estado = erroPorta == null ? "Monitorando (porta " + PORTA + ")" : "Parado";
        String aviso = erroPorta;
        SwingUtilities.invokeLater(() -> {
            JanelaPrincipal janela = new JanelaPrincipal(modelo, erros, fila);
            janela.setEstado(estado);
            janela.setVisible(true);
            janela.iniciarAtualizacao();
            if (aviso != null) {
                JOptionPane.showMessageDialog(janela, aviso, "Porta em uso", JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
