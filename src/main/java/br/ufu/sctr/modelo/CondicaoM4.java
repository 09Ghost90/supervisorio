package br.ufu.sctr.modelo;

import java.util.List;

// Uma condição que existe agora no Módulo 4, com as ocorrências acumuladas (104/2, v1.2).
// estado: "ATIVA", "PAUSADA" (o operador do M4 suspendeu) ou "FALHA" (a avaliação parou por erro).
public record CondicaoM4(int idCondicao, String descricao, String estado, long ocorrencias,
                         List<ContagemIed> porIED) {

    public boolean emFalha() {
        return "FALHA".equals(estado);
    }

    public boolean pausada() {
        return "PAUSADA".equals(estado);
    }

    // "MU 3: 1204; Chave 4: 2" (maiores primeiro), para caber numa célula da tabela.
    public String resumoDispositivos() {
        if (porIED.isEmpty()) {
            return "-";
        }
        StringBuilder sb = new StringBuilder();
        porIED.stream()
                .sorted((a, b) -> Long.compare(b.ocorrencias(), a.ocorrencias()))
                .forEach(c -> sb.append(sb.isEmpty() ? "" : "; ").append(c.rotulo()).append(": ").append(c.ocorrencias()));
        return sb.toString();
    }
}
