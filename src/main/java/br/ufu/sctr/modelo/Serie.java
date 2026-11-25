package br.ufu.sctr.modelo;

// Cópia das medidas de um MU dentro da janela de tempo que a tela mostra (inicio..fim, epoch ms).
// Vetores primitivos em ordem cronológica: a posição i de cada vetor é a mesma medida.
// total = quantas medidas o MU tem no buffer, contando as que ficaram fora da janela.
public record Serie(int idMU, int total, long inicio, long fim,
                    long[] ts, double[] ia, double[] ib, double[] ic, boolean[] evento) {

    public int tamanho() {
        return ts.length;
    }
}
