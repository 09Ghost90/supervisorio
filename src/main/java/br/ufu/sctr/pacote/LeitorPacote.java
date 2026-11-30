package br.ufu.sctr.pacote;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

// Transforma uma linha NDJSON em Pacote, ou recusa com o motivo.
public class LeitorPacote {
    
    // Um único ObjectMapper para o programa todo: é caro de criar e é thread-safe.
    private static final ObjectMapper MAPPER = new ObjectMapper();

    // Atalho para testes: considera que a linha chegou agora.
    public Pacote ler(String linha) throws PacoteInvalidoException {
        return ler(linha, System.currentTimeMillis(), System.nanoTime());
    }

    // recebidoEm/recebidoNs são lidos pela thread de leitura logo depois do readLine().
    public Pacote ler(String linha, long recebidoEm, long recebidoNs) throws PacoteInvalidoException {
        JsonNode raiz;
        try {
            raiz = MAPPER.readTree(linha);
        } catch (JsonProcessingException e) {
            throw new PacoteInvalidoException("JSON inválido: " + e.getOriginalMessage());
        }
        if (raiz == null || !raiz.isObject()) {
            throw new PacoteInvalidoException("a linha não é um objeto JSON");
        }

        Cabecalho cabecalho =  new Cabecalho(
                texto(raiz, "tipo"),
                inteiro(raiz, "versao"),
                texto(raiz, "modulo"),
                inteiro(raiz, "idOrigem"),
                longo(raiz, "seq"),
                longo(raiz, "ts"));

        return new Pacote(cabecalho, raiz, recebidoEm, recebidoNs);
    }

    // Exception auxiliares lançados quando um campo obrigatório está ausente ou é do tipo errado.
    private static String texto(JsonNode raiz, String campo) throws PacoteInvalidoException {
        JsonNode n = raiz.get(campo);
        if (n == null || !n.isTextual()) {
            throw new PacoteInvalidoException("campo '" + campo + "' ausente ou não é texto");
        }
        return n.asText();
    }

    private static int inteiro(JsonNode raiz, String campo) throws PacoteInvalidoException {
        JsonNode n = raiz.get(campo);
        if (n == null || !n.isIntegralNumber() || !n.canConvertToInt()) {
            throw new PacoteInvalidoException("campo '" + campo + "' ausente ou não é inteiro");
        }
        return n.intValue();
    }

    private static long longo(JsonNode raiz, String campo) throws PacoteInvalidoException {
        JsonNode n = raiz.get(campo);
        if (n == null || !n.isIntegralNumber() || !n.canConvertToLong()) {
            throw new PacoteInvalidoException("campo '" + campo + "' ausente ou não é inteiro");
        }
        return n.longValue();
    }


}
