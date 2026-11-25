package br.ufu.sctr.modelo;

// Uma condição do Módulo 4 que foi atendida (104/1, opcional, v1.1).
public record CondicaoAtendida(int idCondicao, String descricao, String tipoDisparo,
                               String moduloDisparo, int idOrigemDisparo, long seqDisparo, long ts) {
}
