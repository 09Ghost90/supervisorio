package br.ufu.sctr.tela;

import br.ufu.sctr.modelo.EstadoChave;
import br.ufu.sctr.rede.GerenciadorComandos;
import br.ufu.sctr.rede.GerenciadorComandos.Situacao;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;

// Área 4: tabela de chaves + comando manual (RF09).
public class PainelChaves extends PainelTabela<LinhaChave> {

    private final GerenciadorComandos comandos;
    private final JButton btnAbrir = new JButton("Abrir");
    private final JButton btnFechar = new JButton("Fechar");
    private final JLabel lblAviso = new JLabel(" ");
    private boolean monitorando = false;

    public PainelChaves(GerenciadorComandos comandos) {
        super("(4) Chaves", List.of(
                new TabelaLinhas.Coluna<>("Chave", LinhaChave::idChave),
                new TabelaLinhas.Coluna<>("Ativo", l -> l.estado().idAtivo()),
                new TabelaLinhas.Coluna<>("Estado", LinhaChave::estadoExibido),
                new TabelaLinhas.Coluna<>("Via", l -> l.estado().origem()),
                new TabelaLinhas.Coluna<>("Hora", l -> Formatos.hora(l.estado().ts())),
                new TabelaLinhas.Coluna<>("Idade", LinhaChave::idadeExibida),
                new TabelaLinhas.Coluna<>("5600", l -> l.conectada() ? "conectada" : "sem conexão"),
                new TabelaLinhas.Coluna<>("Último comando", LinhaChave::comandoExibido)
        ), PainelChaves::cor);
        this.comandos = comandos;

        btnAbrir.addActionListener(e -> comandar("ABRIR"));
        btnFechar.addActionListener(e -> comandar("FECHAR"));
        tabela.getSelectionModel().addListSelectionListener(e -> atualizarBotoes());

        JPanel botoes = new JPanel(new FlowLayout(FlowLayout.LEFT));
        botoes.add(btnAbrir);
        botoes.add(btnFechar);
        botoes.add(lblAviso);
        add(botoes, BorderLayout.SOUTH);
        atualizarBotoes();
    }

    private static Color[] cor(LinhaChave l) {
        if (l.estado().emAlarme() || l.semResposta() || l.desconhecida()
                || (l.comando() != null && l.comando().situacao() == Situacao.REJEITADO)) {
            return new Color[]{Cores.ALARME_FUNDO, Cores.ALARME_TEXTO};
        }
        if (l.pendente()) {
            return new Color[]{Cores.ATENCAO_FUNDO, Cores.ATENCAO_TEXTO};
        }
        if (l.estado().emManutencao()) {
            return new Color[]{Cores.MANUTENCAO_FUNDO, Cores.MANUTENCAO_TEXTO};
        }
        return null;
    }

    // Chamado a cada tique pela JanelaPrincipal.
    // instanteNs = hora do retrato no relógio monotônico, para calcular a idade de cada estado.
    public void atualizar(List<EstadoChave> chaves, boolean monitorando, long instanteNs) {
        this.monitorando = monitorando;
        List<LinhaChave> linhas = new ArrayList<>();
        for (EstadoChave ch : chaves) {
            comandos.conhecerChave(ch.idChave()); // abre a conexão 5600 na primeira vez
            long idadeMs = (instanteNs - ch.recebidoNs()) / 1_000_000 / 100 * 100;
            linhas.add(new LinhaChave(ch, comandos.ultimo(ch.idChave()), comandos.conectada(ch.idChave()), idadeMs));
        }
        Integer selecionada = selecionada();
        if (atualizar(linhas) && selecionada != null) {
            // fireTableDataChanged apaga a seleção: volta a selecionar a mesma chave.
            for (int i = 0; i < linhas.size(); i++) {
                if (linhas.get(i).idChave() == selecionada) {
                    int v = tabela.convertRowIndexToView(i);
                    tabela.setRowSelectionInterval(v, v);
                }
            }
        }
        atualizarBotoes();
    }

    private Integer selecionada() {
        int v = tabela.getSelectedRow();
        return v < 0 ? null : modelo.linha(tabela.convertRowIndexToModel(v)).idChave();
    }

    private LinhaChave linhaSelecionada() {
        int v = tabela.getSelectedRow();
        return v < 0 ? null : modelo.linha(tabela.convertRowIndexToModel(v));
    }

    private void atualizarBotoes() {
        LinhaChave l = linhaSelecionada();
        boolean pode = monitorando && l != null && l.conectada() && !l.pendente();
        btnAbrir.setEnabled(pode);
        btnFechar.setEnabled(pode);
        if (l == null) {
            lblAviso.setText(" ");
        } else if (!l.conectada()) {
            lblAviso.setText("Chave " + l.idChave() + " sem conexão: comando indisponível");
        } else if (l.comando() != null && l.comando().situacao() == Situacao.REJEITADO) {
            lblAviso.setText("Último comando REJEITADO pela chave " + l.idChave());
        } else if (l.desconhecida()) {
            lblAviso.setText("Chave " + l.idChave() + " sem 102/1 há " + l.idadeExibida() + ": estado DESCONHECIDO");
        } else if (l.semResposta()) {
            lblAviso.setText("Chave " + l.idChave() + " não respondeu a 3 envios: INDEFINIDA");
        } else {
            lblAviso.setText(" ");
        }
    }

    private void comandar(String acao) {
        LinhaChave l = linhaSelecionada();
        if (l == null) {
            return;
        }
        int ok = JOptionPane.showConfirmDialog(this,
                acao + " a chave " + l.idChave() + " (" + l.estado().idAtivo() + ")?",
                "Comando manual", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) {
            return;
        }
        String erro = comandos.comandar(l.idChave(), acao);
        if (erro != null) {
            JOptionPane.showMessageDialog(this, erro, "Comando não enviado", JOptionPane.WARNING_MESSAGE);
        }
        atualizarBotoes();
    }
}
