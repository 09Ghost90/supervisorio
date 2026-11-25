package br.ufu.sctr.modelo;

import java.util.List;

// Um evento de proteção (101/1). tsFim = 0 enquanto o evento estiver ativo; o 101/2 preenche.
public record EventoProtecao(String idEvento, int idMU, String idAtivo, String funcao, List<String> fases, double correnteA, long tsInicio, long tsFim) {
    
    public boolean ativo() {
        return tsFim == 0;
    }

    public EventoProtecao encerrar(long ts) {
        return new EventoProtecao(idEvento, idMU, idAtivo, funcao, fases, correnteA, tsInicio, ts);
    }


}
