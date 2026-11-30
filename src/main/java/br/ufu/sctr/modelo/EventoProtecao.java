package br.ufu.sctr.modelo;

import java.util.List;

// Um evento de proteção (101/1). tsFim = 0 enquanto o evento estiver ativo; o 101/2 preenche.
// tsMedida = ts do 99/x que disparou a proteção (contrato, 101/1); 0 se o Módulo 2 não mandou.
public record EventoProtecao(String idEvento, int idMU, String idAtivo, String funcao, List<String> fases,
                             double correnteA, long tsInicio, long tsFim, long tsMedida) {

    public boolean ativo() {
        return tsFim == 0;
    }

    public EventoProtecao encerrar(long ts) {
        return new EventoProtecao(idEvento, idMU, idAtivo, funcao, fases, correnteA, tsInicio, ts, tsMedida);
    }

    // Instante da CAUSA (a medida que disparou). É por ele que o evento é ordenado e marcado no
    // gráfico: o 101/1 pode chegar ao M3 antes do 99/2 que o causou (conexões diferentes).
    public long tsCausa() {
        return tsMedida > 0 ? tsMedida : tsInicio;
    }

    // Tempo que o Módulo 2 levou da medida até emitir o 101/1 (relógios do M1 e do M2). -1 se não há tsMedida.
    public long deteccaoMs() {
        return tsMedida > 0 ? tsInicio - tsMedida : -1;
    }
}
