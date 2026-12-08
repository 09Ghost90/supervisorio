package br.ufu.sctr.tela;

import br.ufu.sctr.rede.GerenciadorComandos;
import br.ufu.sctr.rede.GerenciadorParametros;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.regex.Pattern;

// Janela "Conexões": troca o IP do Módulo 1 (porta 5100) e do Módulo 6 (porta 5600) sem
// reiniciar o supervisório. Campo vazio = sem IP (não tenta conectar).
public class DialogoConexoes extends JDialog {

    // IPv4, IPv6 simples ou nome de máquina. Não resolve DNS aqui: a EDT não pode esperar a rede.
    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9.:\\-]{1,253}");

    public DialogoConexoes(JFrame dono, GerenciadorParametros parametros, GerenciadorComandos comandos) {
        super(dono, "Conexões de saída", true);
        JTextField txtMU = new JTextField(parametros.host(), 18);
        JTextField txtChaves = new JTextField(comandos.host(), 18);
        JLabel lblErro = new JLabel(" ");
        lblErro.setForeground(Cores.ALARME_TEXTO);

        JPanel campos = new JPanel(new GridLayout(2, 2, 6, 6));
        campos.add(new JLabel("IP do Módulo 1 (MUs, porta 5100)"));
        campos.add(txtMU);
        campos.add(new JLabel("IP do Módulo 6 (chaves, porta 5600)"));
        campos.add(txtChaves);

        JButton btnAplicar = new JButton("Aplicar");
        JButton btnFechar = new JButton("Fechar");
        btnAplicar.addActionListener(e -> {
            String mu = txtMU.getText().trim();
            String ch = txtChaves.getText().trim();
            if (!valido(mu) || !valido(ch)) {
                lblErro.setText("IP inválido. Ex.: 172.20.10.7 (vazio = sem IP)");
                return;
            }
            // trocarHost só fecha e cria sockets/threads; a conexão em si acontece nas threads delas.
            parametros.trocarHost(mu);
            comandos.trocarHost(ch);
            dispose();
        });
        btnFechar.addActionListener(e -> dispose());
        getRootPane().setDefaultButton(btnAplicar);

        JPanel botoes = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        botoes.add(btnAplicar);
        botoes.add(btnFechar);

        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        p.add(campos, BorderLayout.NORTH);
        p.add(new JLabel("<html>As conexões abertas são refeitas com o IP novo. Campo vazio: sem IP.<br>"
                + "A conexão com cada MU/chave abre quando ele aparece na porta 5300.</html>"), BorderLayout.CENTER);
        JPanel sul = new JPanel(new BorderLayout());
        sul.add(lblErro, BorderLayout.WEST);
        sul.add(botoes, BorderLayout.EAST);
        p.add(sul, BorderLayout.SOUTH);
        setContentPane(p);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        pack();
        setLocationRelativeTo(dono);
    }

    private static boolean valido(String h) {
        return h.isEmpty() || HOST.matcher(h).matches();
    }
}
