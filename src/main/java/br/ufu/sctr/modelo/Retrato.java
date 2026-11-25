package br.ufu.sctr.modelo;

import java.util.List;

// Cópia do modelo num instante. A tela desenha a partir dela, sem tocar no modelo vivo.
// mus = MUs que já mandaram medida; serie = só a do MU que a tela está mostrando (null se nenhum).
public record Retrato(long instante,
                      List<Integer> mus,
                      Serie serie,
                      List<EventoProtecao> eventos,
                      List<EstadoChave> chaves,
                      List<AlarmeCep> alarmes,
                      List<Emissor> emissores,
                      long ignorados) {
}
