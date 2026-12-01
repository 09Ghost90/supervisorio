package br.ufu.sctr.modelo;

import java.util.List;

// Último relatório periódico do Módulo 4 (104/2, a cada 500 ms, contrato v1.2), já interpretado.
// Os contadores do pacote são ACUMULADOS desde que o Módulo 4 abriu: cada 104/2 substitui o anterior.
//
// Campos do pacote: ts, seq, intervaloMs, pacotesRecebidos, totalOcorrencias, emissoresAtivos,
// emissoresPerdidos, porIED, condicoes.
// Campos calculados aqui:
//  - recebidoEm / recebidoNs: chegada deste relatório (para a idade na tela);
//  - ocorrenciasPorSegundo: taxa nos últimos ~2 s (diferença entre relatórios), NaN no começo;
//  - intervaloUltimoMs / intervaloMaxMs: tempo entre os dois últimos 104/2 e o pior desde o
//    último reinício do M4 (chegada, relógio monotônico); -1 se ainda não há dois;
//  - recebidos: quantos 104/2 chegaram desde que o supervisório abriu;
//  - reinicios: quantas vezes o Módulo 4 reiniciou (contadores voltaram a zero);
//  - somaConfere: soma de porIED[].ocorrencias == totalOcorrencias (regra da especificação).
public record RelatorioM4(long ts,
                          long seq,
                          long recebidoEm,
                          long recebidoNs,
                          int intervaloMs,
                          long pacotesRecebidos,
                          long totalOcorrencias,
                          int emissoresAtivos,
                          int emissoresPerdidos,
                          List<ContagemIed> porIED,
                          List<CondicaoM4> condicoes,
                          double ocorrenciasPorSegundo,
                          long intervaloUltimoMs,
                          long intervaloMaxMs,
                          long recebidos,
                          int reinicios,
                          boolean somaConfere) {

    // Três períodos sem relatório: a tela marca como atrasado.
    public long limiteAtrasoMs() {
        return 3L * Math.max(intervaloMs, 1);
    }
}
