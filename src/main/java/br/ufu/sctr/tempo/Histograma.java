package br.ufu.sctr.tempo;

// Histograma de tempos em microssegundos, com faixas de largura fixa.
// Guarda só contadores (memória fixa, sem lixo para o GC) e dá média, p50, p95, p99 e máximo.
// Valores acima da última faixa caem numa faixa de "estouro"; o máximo é sempre exato.
// Várias threads registram ao mesmo tempo, por isso os métodos são synchronized.
public final class Histograma {

    // Um resumo imutável, para a tela e o log.
    public record Resumo(long n, double mediaUs, long p50Us, long p95Us, long p99Us, long maxUs, long acimaDoLimite) {

        public static final Resumo VAZIO = new Resumo(0, 0, 0, 0, 0, 0, 0);

        public double mediaMs() { return mediaUs / 1000.0; }
        public double p95Ms() { return p95Us / 1000.0; }
        public double p99Ms() { return p99Us / 1000.0; }
        public double maxMs() { return maxUs / 1000.0; }
    }

    private final long larguraUs;
    private final long limiteUs;    // deadline/meta: conta quantas amostras passaram dele
    private final int[] contagem;   // última posição = estouro
    private long n;
    private long somaUs;
    private long maxUs;
    private long acima;

    // larguraUs = resolução; faixas = quantas faixas (alcance = larguraUs * faixas).
    public Histograma(long larguraUs, int faixas, long limiteUs) {
        this.larguraUs = larguraUs;
        this.limiteUs = limiteUs;
        this.contagem = new int[faixas + 1];
    }

    public synchronized void registrar(long us) {
        if (us < 0) {
            us = 0; // relógios de máquinas diferentes podem dar diferença negativa
        }
        int i = (int) Math.min(us / larguraUs, contagem.length - 1);
        contagem[i]++;
        n++;
        somaUs += us;
        if (us > maxUs) {
            maxUs = us;
        }
        if (limiteUs > 0 && us > limiteUs) {
            acima++;
        }
    }

    public synchronized Resumo resumo() {
        if (n == 0) {
            return Resumo.VAZIO;
        }
        return new Resumo(n, (double) somaUs / n, percentil(0.50), percentil(0.95), percentil(0.99), maxUs, acima);
    }

    public synchronized void zerar() {
        java.util.Arrays.fill(contagem, 0);
        n = 0;
        somaUs = 0;
        maxUs = 0;
        acima = 0;
    }

    // Menor valor v tal que pelo menos q*n amostras são <= v (borda superior da faixa).
    private long percentil(double q) {
        long alvo = (long) Math.ceil(q * n);
        long acumulado = 0;
        for (int i = 0; i < contagem.length; i++) {
            acumulado += contagem[i];
            if (acumulado >= alvo) {
                if (i == contagem.length - 1) {
                    return maxUs;
                }
                return Math.min((i + 1) * larguraUs, maxUs);
            }
        }
        return maxUs;
    }
}
