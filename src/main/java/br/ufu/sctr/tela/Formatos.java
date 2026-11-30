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

    // Idade de um dado: "0,3 s", "12 s", "3 min".
    public static String idade(long ms) {
        if (ms < 10_000) {
            return String.format("%.1f s", ms / 1000.0);
        }
        if (ms < 120_000) {
            return (ms / 1000) + " s";
        }
        return (ms / 60_000) + " min";
    }

    // Número de ms sem casas quando é inteiro (50, 1000) e com uma casa senão.
    public static String ms(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.1f", v);
    }

    // Linha de texto embaixo do gráfico, com a idade da última medida (agora - ts).
    public static String resumoSerie(Serie s, long agora) {
        if (s == null) {
            return " ";
        }
        String texto = "  MU " + s.idMU() + ": " + s.tamanho() + " medidas na janela, " + s.total() + " no buffer";
        if (s.tamanho() > 0) {
            int u = s.tamanho() - 1;
            texto += "   |   última às " + hora(s.ts()[u]) + " (há " + idade(Math.max(0, agora - s.ts()[u])) + ")"
                    + (s.evento()[u] ? " (EVENTO)" : "");
        }
        return texto;
    }
}
