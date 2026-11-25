package br.ufu.sctr.modelo;

// Guarda as últimas N medidas de um MU. Quando enche, a mais antiga é sobrescrita,
// então a memória nunca passa de N posições (RNF03).
// Usa um vetor primitivo por campo em vez de um objeto por medida: 60.000 medidas ocupam
// cerca de 2 MB e não criam lixo para o coletor a cada pacote.
public class BufferCircular {

    private final long[] ts;
    private final double[] ia;
    private final double[] ib;
    private final double[] ic;
    private final boolean[] evento;
    private int proxima = 0;    // posição onde entra a próxima medida
    private int quantidade = 0; // quantidade atual de medidas

    public BufferCircular(int capacidade) {
        ts = new long[capacidade];
        ia = new double[capacidade];
        ib = new double[capacidade];
        ic = new double[capacidade];
        evento = new boolean[capacidade];
    }

    public void adicionar(Medida m) {
        ts[proxima] = m.ts();
        ia[proxima] = m.ia();
        ib[proxima] = m.ib();
        ic[proxima] = m.ic();
        evento[proxima] = m.evento();
        proxima = (proxima + 1) % ts.length;
        if (quantidade < ts.length) {
            quantidade++;
        }
    }

    // ts da medida mais nova, ou 0 se o buffer estiver vazio.
    public long ultimoTs() {
        return quantidade == 0 ? 0 : ts[(proxima - 1 + ts.length) % ts.length];
    }

    // Copia, em ordem cronológica, só as medidas com ts >= inicio (a janela que a tela mostra),
    // mais uma medida anterior, para a linha do gráfico entrar pela borda esquerda.
    public Serie copiarJanela(int idMU, long inicio, long fim) {
        int n = 0;
        while (n < quantidade && ts[(proxima - 1 - n + ts.length) % ts.length] >= inicio) {
            n++;
        }
        if (n < quantidade) {
            n++;
        }
        long[] cTs = new long[n];
        double[] cIa = new double[n];
        double[] cIb = new double[n];
        double[] cIc = new double[n];
        boolean[] cEvento = new boolean[n];
        int primeira = (proxima - n + ts.length) % ts.length;
        for (int i = 0; i < n; i++) {
            int j = (primeira + i) % ts.length;
            cTs[i] = ts[j];
            cIa[i] = ia[j];
            cIb[i] = ib[j];
            cIc[i] = ic[j];
            cEvento[i] = evento[j];
        }
        return new Serie(idMU, quantidade, inicio, fim, cTs, cIa, cIb, cIc, cEvento);
    }

    public int quantidade() {
        return quantidade;
    }
}
