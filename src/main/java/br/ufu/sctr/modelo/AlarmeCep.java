package br.ufu.sctr.modelo;

import java.util.List;

// Um alarme do CEP (103/2), já com as regras de crescimento e fim do Contrato v1.1.
public record AlarmeCep(String idAlarme, String regra, int codigoEvento, int quantidadeEventos, List<Integer> casasAfetadas, String quadra, long tsInicio, long tsFim, long seq, boolean encerrado){

    public AlarmeCep marcarEncerrado() {
        return new AlarmeCep(idAlarme, regra, codigoEvento, quantidadeEventos, casasAfetadas,
                quadra, tsInicio, tsFim, seq, true);
    }
}