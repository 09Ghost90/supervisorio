package br.ufu.sctr.modelo;

import java.util.List;

// Um alarme do CEP (103/2), já com as regras de crescimento e fim do Contrato v1.1.
// causa: equipamento da causa raiz (regra R3), ex. "transformador T-00537"; "-" quando não vem.
public record AlarmeCep(String idAlarme, String regra, int codigoEvento, int quantidadeEventos, List<Integer> casasAfetadas, String quadra, String causa, long tsInicio, long tsFim, long seq, boolean encerrado){

    public AlarmeCep marcarEncerrado() {
        return new AlarmeCep(idAlarme, regra, codigoEvento, quantidadeEventos, casasAfetadas,
                quadra, causa, tsInicio, tsFim, seq, true);
    }
}