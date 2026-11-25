package br.ufu.sctr.rede;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

// Monta os pacotes que o Módulo 3 envia (102/10, 100/11 e o heartbeat 1/1).
// Todo pacote começa pelo cabeçalho comum do contrato (seção 2).
public final class Envio {

    public static final String MODULO = "3";
    public static final int ID_ORIGEM = 1;
    public static final int VERSAO = 1;

    private static final ObjectMapper JSON = new ObjectMapper();

    private Envio() {
    }

    public static ObjectNode cabecalho(String tipo, long seq) {
        ObjectNode n = JSON.createObjectNode();
        n.put("tipo", tipo);
        n.put("versao", VERSAO);
        n.put("modulo", MODULO);
        n.put("idOrigem", ID_ORIGEM);
        n.put("seq", seq);
        n.put("ts", System.currentTimeMillis());
        return n;
    }

    // Uma linha NDJSON: o JSON inteiro numa linha, terminado por \n.
    public static String linha(ObjectNode pacote) {
        try {
            return JSON.writeValueAsString(pacote) + "\n";
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Falha ao gerar JSON", e);
        }
    }
}
