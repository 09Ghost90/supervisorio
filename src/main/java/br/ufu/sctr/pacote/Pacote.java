package br.ufu.sctr.pacote;

import com.fasterxml.jackson.databind.JsonNode;

// Um pacote já validado: cabeçalho, JSON completo e o instante de chegada em dois relógios:
//  - recebidoEm (epoch ms, relógio de parede): só para comparar com o ts do emissor (fim a fim,
//    offset de relógio) e para mostrar horas na tela;
//  - recebidoNs (System.nanoTime, relógio monotônico): para todo INTERVALO medido aqui dentro
//    (timeouts, atraso até a tela, espera na fila, jitter). O nanoTime nunca salta quando o
//    NTP corrige a hora; o currentTimeMillis salta.
public record Pacote(Cabecalho cabecalho, JsonNode corpo, long recebidoEm, long recebidoNs) {

}
