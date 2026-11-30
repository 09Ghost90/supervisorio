package br.ufu.sctr.modelo;

// Último estado confirmado de uma chave (102/1 ou 102/11). Nunca o estado comandado.
// modo (v1.1): "NORMAL" ou "MANUTENCAO". Em manutenção o estado continua "ABERTA".
// recebidoNs: chegada aqui (relógio monotônico), para a tela calcular a IDADE do dado.
public record EstadoChave(int idChave, String idAtivo, String estado, String modo, String origem, long ts,
                          long recebidoNs) {

    // O Módulo 6 manda 102/1 a cada 1 s. Sem nenhum há mais de 2 s, o estado é DESCONHECIDO.
    public static final long VALIDADE_MS = 2000;

    // FALHA e INDEFINIDA aparecem em cor de alarme na tela (RF04).
    public boolean emAlarme() {
        return "FALHA".equals(estado) || "INDEFINIDA".equals(estado);
    }

    public boolean emManutencao() {
        return "MANUTENCAO".equals(modo);
    }
}
