package br.ufu.sctr.tela;

import br.ufu.sctr.rede.GerenciadorParametros;
import br.ufu.sctr.rede.GerenciadorParametros.Requisicao;
import br.ufu.sctr.rede.GerenciadorParametros.Situacao;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.Timer;
import java.awt.GridLayout;

// Janela pequena para enviar um 100/11 a um MU (RF08, v1.1).
public class DialogoParametros extends JDialog {

    private static final String[] PARAMETROS = {
            "intervaloEnvioMs",
            "canalA.habilitado", "canalB.habilitado", "canalC.habilitado",
            "canalA.ganho", "canalB.ganho", "canalC.ganho"
    };

    public DialogoParametros(JFrame dono, int idMU, GerenciadorParametros parametros) {
        super(dono, "Parametrizar MU " + idMU, false);
        JComboBox<String> cbParametro = new JComboBox<>(PARAMETROS);
        cbParametro.setEditable(true);
        JTextField txtValor = new JTextField("100");
        JLabel lblSituacao = new JLabel(" ");
        JButton btnEnviar = new JButton("Enviar");

        JPanel p = new JPanel(new GridLayout(4, 2, 6, 6));
        p.add(new JLabel("Parâmetro"));
        p.add(cbParametro);
        p.add(new JLabel("Valor"));
        p.add(txtValor);
        p.add(btnEnviar);
        p.add(new JLabel());
        p.add(new JLabel("Situação"));
        p.add(lblSituacao);
        setContentPane(p);

        int[] atual = {0};
        btnEnviar.addActionListener(e -> {
            try {
                double valor = Double.parseDouble(txtValor.getText().trim().replace(',', '.'));
                atual[0] = parametros.enviar(idMU, (String) cbParametro.getSelectedItem(), valor);
                btnEnviar.setEnabled(false);
            } catch (NumberFormatException ex) {
                lblSituacao.setText("valor inválido");
            }
        });
        // Acompanha a resposta sem bloquear a EDT.
        Timer t = new Timer(50, e -> {
            Requisicao r = atual[0] == 0 ? null : parametros.requisicao(atual[0]);
            if (r == null) {
                return;
            }
            lblSituacao.setText(r.situacao() + (r.motivo().isEmpty() ? "" : ": " + r.motivo()));
            btnEnviar.setEnabled(r.situacao() != Situacao.PENDENTE);
        });
        t.start();
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                t.stop();
            }
        });
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        pack();
        setLocationRelativeTo(dono);
    }
}
