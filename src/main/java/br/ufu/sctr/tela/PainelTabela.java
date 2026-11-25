package br.ufu.sctr.tela;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.util.List;
import java.util.function.Function;

// Uma área da tela com título (null = sem borda) e uma tabela. A cor de cada linha vem de uma função:
// devolve {fundo, texto} para a linha, ou null para as cores normais.
public class PainelTabela<T> extends JPanel {

    protected final TabelaLinhas<T> modelo;
    protected final JTable tabela;

    public PainelTabela(String titulo, List<TabelaLinhas.Coluna<T>> colunas, Function<T, Color[]> cor) {
        super(new BorderLayout());
        if (titulo != null) {
            setBorder(BorderFactory.createTitledBorder(titulo));
        }
        modelo = new TabelaLinhas<>(colunas);
        tabela = new JTable(modelo);
        tabela.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabela.setFillsViewportHeight(true);
        tabela.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object valor, boolean selecionada,
                                                           boolean foco, int linha, int coluna) {
                Component c = super.getTableCellRendererComponent(t, valor, selecionada, foco, linha, coluna);
                if (!selecionada) {
                    Color[] cores = cor.apply(modelo.linha(t.convertRowIndexToModel(linha)));
                    c.setBackground(cores != null ? cores[0] : t.getBackground());
                    c.setForeground(cores != null ? cores[1] : t.getForeground());
                }
                return c;
            }
        });
        add(new JScrollPane(tabela), BorderLayout.CENTER);
    }

    // Chamado a cada tique, na EDT.
    public boolean atualizar(List<T> linhas) {
        return modelo.setLinhas(linhas);
    }
}
