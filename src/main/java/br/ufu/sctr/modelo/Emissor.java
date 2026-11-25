package br.ufu.sctr.modelo;

// Situação de um emissor (módulo + idOrigem) no momento em que o retrato foi tirado.
public record Emissor(String modulo, int idOrigem, long ultimoRecebimento, long ultimoSeq, long perdidos, long duplicados, boolean conectado) {
    
    public String chave() {
        return modulo + ":" + idOrigem;
    }
}
