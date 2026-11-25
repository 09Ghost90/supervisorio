package br.ufu.sctr.tela;

import br.ufu.sctr.modelo.AlarmeCep;
import br.ufu.sctr.modelo.Emissor;
import br.ufu.sctr.modelo.EstadoChave;
import br.ufu.sctr.modelo.EventoProtecao;
import br.ufu.sctr.modelo.Serie;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// Transforma partes do retrato em texto para as áreas da tela.
// Provisório: na etapa 9 o texto das listas dá lugar às tabelas.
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

    public static String eventos(List<EventoProtecao> eventos) {
        if (eventos.isEmpty()) {
            return "Nenhum evento de proteção.";
        }
        // Ativos primeiro; dentro de cada grupo, o mais recente primeiro.
        List<EventoProtecao> ordem = new ArrayList<>(eventos);
        ordem.sort(Comparator.comparing(EventoProtecao::ativo).reversed()
                .thenComparing(Comparator.comparingLong(EventoProtecao::tsInicio).reversed()));
        StringBuilder sb = new StringBuilder();
        for (EventoProtecao ev : ordem) {
            sb.append(ev.ativo() ? "ATIVO      " : "encerrado  ")
                    .append(hora(ev.tsInicio())).append("  MU ").append(ev.idMU())
                    .append("  F").append(ev.funcao()).append("  fases ").append(String.join(",", ev.fases()))
                    .append("  (").append(ev.idEvento()).append(")\n");
        }
        return sb.toString();
    }

    public static String chaves(List<EstadoChave> chaves) {
        if (chaves.isEmpty()) {
            return "Nenhuma chave informou estado.";
        }
        StringBuilder sb = new StringBuilder();
        for (EstadoChave ch : chaves) {
            sb.append(String.format("Chave %-3d %-8s %-10s via %-6s às %s%s%n", ch.idChave(), ch.idAtivo(),
                    ch.estado(), ch.origem(), hora(ch.ts()), ch.emAlarme() ? "  <- ALARME" : ""));
        }
        return sb.toString();
    }

    public static String alarmes(List<AlarmeCep> alarmes) {
        if (alarmes.isEmpty()) {
            return "Nenhum alarme do CEP.";
        }
        // Abertos primeiro; dentro de cada grupo, o mais recente primeiro.
        List<AlarmeCep> ordem = new ArrayList<>(alarmes);
        ordem.sort(Comparator.comparing(AlarmeCep::encerrado)
                .thenComparing(Comparator.comparingLong(AlarmeCep::tsFim).reversed()));
        StringBuilder sb = new StringBuilder();
        for (AlarmeCep a : ordem) {
            sb.append(a.encerrado() ? "encerrado  " : "ABERTO     ")
                    .append("quadra ").append(a.quadra())
                    .append("  código ").append(a.codigoEvento())
                    .append("  ").append(a.quantidadeEventos()).append(" eventos")
                    .append("  ").append(a.casasAfetadas().size()).append(" casas")
                    .append("  desde ").append(hora(a.tsInicio()))
                    .append("  (").append(a.idAlarme()).append(")\n");
        }
        return sb.toString();
    }

    public static String emissores(List<Emissor> emissores) {
        if (emissores.isEmpty()) {
            return "Nenhum emissor conectou ainda.";
        }
        StringBuilder sb = new StringBuilder();
        for (Emissor e : emissores) {
            sb.append(String.format("Módulo %-2s id %-3d ", e.modulo(), e.idOrigem()));
            if (e.conectado()) {
                sb.append("conectado    ");
            } else {
                sb.append("DESCONECTADO desde ").append(hora(e.ultimoRecebimento())).append("  ");
            }
            sb.append("seq ").append(e.ultimoSeq())
                    .append("  perdidos ").append(e.perdidos())
                    .append("  duplicados ").append(e.duplicados()).append('\n');
        }
        return sb.toString();
    }
}