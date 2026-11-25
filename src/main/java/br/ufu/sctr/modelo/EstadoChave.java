package br.ufu.sctr.modelo;

public record EstadoChave(int idChave, String idAtivo, String estado, String origem, long ts) {

    // FALHA e INDEFINIDA aparecem em cor de alarme na tela (RF04).
    public boolean emAlarme() {
        return "FALHA".equals(estado) || "INDEFINIDA".equals(estado);
    }
    
}
