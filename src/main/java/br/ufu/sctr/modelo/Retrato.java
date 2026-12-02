package br.ufu.sctr.modelo;

import java.util.List;

// Cópia do modelo num instante. A tela desenha a partir dela, sem tocar no modelo vivo.
// mus = MUs que já mandaram medida; serie = só a do MU que a tela está mostrando (null se nenhum).
// condicoes = últimos avisos de condição atendida do Módulo 4 (104/1); avisos104 = total recebido.
// relatorioM4 = último relatório periódico do Módulo 4 (104/2, v1.2), ou null se nenhum chegou.
// instante/instanteNs: hora do retrato nos dois relógios (parede e monotônico).
// recebidoNsMaisAntigo / tsMaisAntigo: chegada (nanoTime) e ts do emissor do pacote mais antigo
// aplicado desde o retrato anterior (0 se nenhum). Servem para medir o atraso até a tela (RNF01),
// local e fim a fim.
public record Retrato(long instante,
                      long instanteNs,
                      List<Integer> mus,
                      Serie serie,
                      List<EventoProtecao> eventos,
                      List<EstadoChave> chaves,
                      List<AlarmeCep> alarmes,
                      List<Emissor> emissores,
                      long ignorados,
                      List<CondicaoAtendida> condicoes,
                      long avisos104,
                      RelatorioM4 relatorioM4,
                      long recebidoNsMaisAntigo,
                      long tsMaisAntigo,
                      Contadores contadores) {

    // Totais desde o início (as listas acima guardam só os últimos 200 itens).
    // eventos = 101/1 novos (f50 + f51 + outras funções); alarmes = alarmes do CEP novos (103/2).
    public record Contadores(long eventos, long f50, long f51, long alarmes) {
    }
}
