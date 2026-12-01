package br.ufu.sctr.pacote;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

// Leitura dos campos do corpo de um pacote. Campo obrigatório faltando ou com tipo errado.
// lança PacoteInvalidoException (Contrato, seção B); campo opcional tem um valor default.
public class Campos {
    
    private Campos() {
    }

    // Verifica se o campo obrigatório está presente e é do tipo correto, e retorna seu valor.
    public static String texto(JsonNode corpo, String campo) throws PacoteInvalidoException {
        JsonNode n = corpo.get(campo);
        if (n == null || !n.isTextual()) {
            throw new PacoteInvalidoException("campo '" + campo + "' ausente ou não é texto");
        }
        // Retorna o valor do campo
        return n.asText();
    }
    
    // textoOpcional
    public static String textoOpcional(JsonNode corpo, String campo, String valorDefault) throws PacoteInvalidoException {
        JsonNode n = corpo.get(campo);
        return n != null && n.isTextual() ? n.asText(): valorDefault;
    }

    // inteiro
    public static int inteiro(JsonNode corpo, String campo) throws PacoteInvalidoException{
        JsonNode n = corpo.get(campo);
        if (n == null || !n.isIntegralNumber() || !n.canConvertToInt()) {
            throw new PacoteInvalidoException("campo '" + campo + "' ausente ou não é inteiro");
        }
        return n.asInt();
    }
    
    // longo obrigatório (contadores do 104/2)
    public static long longo(JsonNode corpo, String campo) throws PacoteInvalidoException {
        JsonNode n = corpo.get(campo);
        if (n == null || !n.isIntegralNumber() || !n.canConvertToLong()) {
            throw new PacoteInvalidoException("campo '" + campo + "' ausente ou não é inteiro");
        }
        return n.longValue();
    }

    // Lista obrigatória: devolve o nó do array, ou lança se faltar ou não for lista.
    public static JsonNode lista(JsonNode corpo, String campo) throws PacoteInvalidoException {
        JsonNode n = corpo.get(campo);
        if (n == null || !n.isArray()) {
            throw new PacoteInvalidoException("campo '" + campo + "' ausente ou não é lista");
        }
        return n;
    }

    // longoOpcional
    public static long longoOpcional(JsonNode corpo, String campo, long valorDefault) throws PacoteInvalidoException {
        JsonNode n = corpo.get(campo);
        return n != null && n.isIntegralNumber() && n.canConvertToLong() ? n.longValue() : valorDefault;
    }

    // numeroDouble
    public static double numero(JsonNode corpo, String campo) throws
    PacoteInvalidoException {
        JsonNode n = corpo.get(campo);
        if (n == null || !n.isNumber()) {
            throw new PacoteInvalidoException("campo '" + campo + "' ausente ou não é número");
        }
        return n.doubleValue();
    }
    
    // numeroDoubleOpcional
    public static double numeroOpcional(JsonNode corpo, String campo, double valorDefault) {
        JsonNode n = corpo.get(campo);
        return n != null && n.isNumber() ? n.doubleValue() : valorDefault;
    }
    
    // List
    public static List<String> listaTexto(JsonNode corpo, String campo) {
        List<String> lista = new ArrayList<>();
        JsonNode n = corpo.get(campo);
        if (n != null && n.isArray()) {
            for (JsonNode item : n) {
                lista.add(item.asText());
            }
        }
        return lista;
    }

    // List de Inteiros
    public static List<Integer> listaInteiro(JsonNode corpo, String campo) {
        List<Integer> lista = new ArrayList<>();
        JsonNode n = corpo.get(campo);
        if (n != null && n.isArray()) {
            for (JsonNode item : n) {
                if (item.canConvertToInt()) {
                    lista.add(item.intValue());
                }
            }
        }

        return lista;

    }
}
