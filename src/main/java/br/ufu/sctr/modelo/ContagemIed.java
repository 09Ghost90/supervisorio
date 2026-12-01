package br.ufu.sctr.modelo;

// Ocorrências acumuladas de um dispositivo no relatório 104/2 do Módulo 4 (v1.2).
// chaveIED é o idMU como texto ("3") ou "modulo#idOrigem" quando o pacote não tem idMU ("6#4").
public record ContagemIed(String chaveIED, long ocorrencias) {

    // Nome para a tela, como sugere a especificação do Módulo 4 (seção 5.4).
    public String rotulo() {
        int cerquilha = chaveIED.indexOf('#');
        if (cerquilha < 0) {
            return "MU " + chaveIED;
        }
        String modulo = chaveIED.substring(0, cerquilha);
        String id = chaveIED.substring(cerquilha + 1);
        return switch (modulo) {
            case "6" -> "Chave " + id;
            case "2" -> "M2 (proteção)";
            case "3" -> "M3 (operador)";
            default -> "M" + modulo + " #" + id;
        };
    }
}
