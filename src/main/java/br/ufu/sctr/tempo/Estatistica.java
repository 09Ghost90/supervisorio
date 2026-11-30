package br.ufu.sctr.tempo;

// Uma grandeza de tempo medida pelo programa (ex.: atraso até a tela, espera na fila).
// Mantém dois histogramas:
//  - janela: os últimos 10 s, zerado a cada linha de log;
//  - acumulado: desde o fim do aquecimento do JIT (primeiros 10 s), é o que vai para o relatório.
public final class Estatistica {

    // Até este instante (nanoTime) o programa está "aquecendo": o JIT ainda está compilando
    // os métodos quentes e os tempos não representam o regime. Fica fora do acumulado.
    private static volatile long fimAquecimentoNs = System.nanoTime() + 10_000_000_000L;

    private final String nome;
    private final long limiteUs;
    private final Histograma janela;
    private final Histograma acumulado;

    // limiteMs = meta ou deadline (0 = sem limite); alcanceMs = até onde as faixas vão;
    // resolucaoUs = largura de cada faixa.
    public Estatistica(String nome, double limiteMs, long alcanceMs, long resolucaoUs) {
        this.nome = nome;
        this.limiteUs = (long) (limiteMs * 1000);
        int faixas = (int) (alcanceMs * 1000 / resolucaoUs);
        this.janela = new Histograma(resolucaoUs, faixas, limiteUs);
        this.acumulado = new Histograma(resolucaoUs, faixas, limiteUs);
    }

    public static boolean aquecendo() {
        return System.nanoTime() < fimAquecimentoNs;
    }

    public void registrarNs(long ns) {
        registrarUs(ns / 1000);
    }

    public void registrarMs(long ms) {
        registrarUs(ms * 1000);
    }

    public void registrarUs(long us) {
        janela.registrar(us);
        if (!aquecendo()) {
            acumulado.registrar(us);
        }
    }

    public String nome() {
        return nome;
    }

    public double limiteMs() {
        return limiteUs / 1000.0;
    }

    public Histograma.Resumo acumulado() {
        return acumulado.resumo();
    }

    // Devolve o resumo dos últimos 10 s e começa uma janela nova.
    public Histograma.Resumo fecharJanela() {
        Histograma.Resumo r = janela.resumo();
        janela.zerar();
        return r;
    }
}
