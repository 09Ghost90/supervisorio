package br.ufu.sctr.modelo;

// Um ponto da série temporal de corrente de um MU (99/1 ou 99/2)
// ts: timestamp
// ia, ib, ic: correntes de fase (A)
// evento: true se houve evento de alarme (corrente > 1,5A)

public record Medida(long ts, double ia, double ib, double ic, boolean evento) {
    
}
