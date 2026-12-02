package br.ufu.sctr.tela;

import javax.swing.table.AbstractTableModel;
import java.util.List;
import java.util.function.Function;

// Modelo de JTable genérico: cada linha é um objeto (um record do retrato) e cada coluna
// é uma função que tira um valor dele. Evita escrever um TableModel por área.
public class TabelaLinhas<T> extends AbstractTableModel {

    public record Coluna<T>(String titulo, Function<T, Object> valor) {
    }

    private final List<Coluna<T>> colunas;
    private List<T> linhas = List.of();

    public TabelaLinhas(List<Coluna<T>> colunas) {
        this.colunas = colunas;
    }

    // Troca as linhas só se mudaram (records comparam por valor). Devolve true se trocou.
    public boolean setLinhas(List<T> novas) {
        if (novas.equals(linhas)) {
            return false;
        }
        boolean mesmoTamanho = novas.size() == linhas.size();
        linhas = List.copyOf(novas);
        if (mesmoTamanho && !linhas.isEmpty()) {
            // Só os valores mudaram: fireTableRowsUpdated mantém a seleção. fireTableDataChanged
            // a apagaria a cada tique, desabilitando os botões por um instante e engolindo o clique.
            fireTableRowsUpdated(0, linhas.size() - 1);
        } else {
            fireTableDataChanged();
        }
        return true;
    }

    public T linha(int indiceModelo) {
        return linhas.get(indiceModelo);
    }

    public List<T> linhas() {
        return linhas;
    }

    @Override
    public int getRowCount() {
        return linhas.size();
    }

    @Override
    public int getColumnCount() {
        return colunas.size();
    }

    @Override
    public String getColumnName(int coluna) {
        return colunas.get(coluna).titulo();
    }

    @Override
    public Object getValueAt(int linha, int coluna) {
        return colunas.get(coluna).valor().apply(linhas.get(linha));
    }
}
