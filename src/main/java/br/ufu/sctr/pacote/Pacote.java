package br.ufu.sctr.pacote;

import com.fasterxml.jackson.databind.JsonNode;

// Um pacote já validado: cabeçalho, JSON completo e instante de chegada (para o RNF01).
public record Pacote(Cabecalho cabecalho, JsonNode corpo, long recebidoEm) {

}

