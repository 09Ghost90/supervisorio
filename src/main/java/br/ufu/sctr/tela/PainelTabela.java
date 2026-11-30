package br.ufu.sctr.tela;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.List;
import java.util.function.Function;

// Uma área da tela com título (null = sem borda) e uma tabela. A cor de cada linha vem de uma função:
// devolve {fundo, texto} para a linha, ou null para as cores normais.
public class PainelTabela<T> extends JPanel {

    protected final TabelaLinhas<T> modelo;
    protected final JTable tabela;
    // Largura de cada coluna: só cresce, para a tabela não "pular" a cada tique.
    private final int[] larguras;
    private static final int MAX_LINHAS_MEDIDAS = 200;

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
        larguras = new int[colunas.size()];
        JScrollPane rolagem = new JScrollPane(tabela);
        rolagem.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                ajustarColunas();
            }
        });
        add(rolagem, BorderLayout.CENTER);
        ajustarColunas();
    }

    // Chamado a cada tique, na EDT.
    public boolean atualizar(List<T> linhas) {
        boolean mudou = modelo.setLinhas(linhas);
        if (mudou) {
            ajustarColunas();
        }
        return mudou;
    }

    // Cada coluna fica do tamanho do maior texto (título ou valor), para nada aparecer cortado
    // com "...". Se a soma passar da largura visível, a tabela ganha barra de rolagem horizontal
    // em vez de espremer as colunas.
    private void ajustarColunas() {
        TableColumnModel cm = tabela.getColumnModel();
        int linhas = Math.min(tabela.getRowCount(), MAX_LINHAS_MEDIDAS);
        int total = 0;
        for (int c = 0; c < cm.getColumnCount(); c++) {
            TableColumn col = cm.getColumn(c);
            int w = tabela.getTableHeader().getDefaultRenderer()
                    .getTableCellRendererComponent(tabela, col.getHeaderValue(), false, false, -1, c)
                    .getPreferredSize().width;
            for (int r = 0; r < linhas; r++) {
                w = Math.max(w, tabela.prepareRenderer(tabela.getCellRenderer(r, c), r, c).getPreferredSize().width);
            }
            larguras[c] = Math.max(larguras[c], w + 14);
            col.setPreferredWidth(larguras[c]);
            col.setMinWidth(Math.min(larguras[c], 60));
            total += larguras[c];
        }
        int visivel = tabela.getParent() == null ? 0 : tabela.getParent().getWidth();
        tabela.setAutoResizeMode(visivel > 0 && total > visivel ? JTable.AUTO_RESIZE_OFF
                : JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
    }
}
