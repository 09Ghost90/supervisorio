package br.ufu.sctr.tela;

import br.ufu.sctr.modelo.Serie;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

// Formatação de horas e do resumo da série. As listas viraram tabelas na etapa 9.
public class Formatos {

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault());

    private static final DateTimeFormatter HORA_CURTA = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private Formatos() {
    }

    public static String hora(long epochMs) {
        return HORA.format(Instant.ofEpochMilli(epochMs));
    }

    // Para os rótulos do eixo do tempo no gráfico.
    public static String horaCurta(long epochMs) {
        return HORA_CURTA.format(Instant.ofEpochMilli(epochMs));
    }

    // Linha de texto embaixo do gráfico.
    public static String resumoSerie(Serie s) {
        if (s == null) {
            return " ";
        }
        String texto = "  MU " + s.idMU() + ": " + s.tamanho() + " medidas na janela, " + s.total() + " no buffer";
        if (s.tamanho() > 0) {
            int u = s.tamanho() - 1;
            texto += "   |   última às " + hora(s.ts()[u]) + (s.evento()[u] ? " (EVENTO)" : "");
        }
        return texto;
    }
}
