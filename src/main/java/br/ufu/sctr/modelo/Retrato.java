package br.ufu.sctr.modelo;

import java.util.List;

// Cópia do modelo num instante. A tela desenha a partir dela, sem tocar no modelo vivo.
// mus = MUs que já mandaram medida; serie = só a do MU que a tela está mostrando (null se nenhum).
// condicoes = condições do Módulo 4 atendidas (104/1, v1.1).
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
                      long recebidoNsMaisAntigo,
                      long tsMaisAntigo) {
}
