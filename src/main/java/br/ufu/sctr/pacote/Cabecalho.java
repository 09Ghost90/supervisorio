package br.ufu.sctr.pacote;

// Os 6 campos obrigatórios em todo pacote:
public record Cabecalho(String tipo, int versao, String modulo, int idOrigem, long seq, long ts) {

}
