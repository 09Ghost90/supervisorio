package br.ufu.sctr.modelo;

import br.ufu.sctr.pacote.Cabecalho;
import br.ufu.sctr.pacote.Campos;
import br.ufu.sctr.pacote.Pacote;
import br.ufu.sctr.pacote.PacoteInvalidoException;
import br.ufu.sctr.tempo.Latencias;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.logging.Level;
import java.util.logging.Logger;

// Estado do sistema em memória (TR-03, bloco "Estado do sistema").
// Só a thread do modelo chama aplicar(); a tela chama retrato(). Os dois são synchronized,
// então nunca rodam ao mesmo tempo e a tela nunca vê um estado pela metade.
// Os emissores (seq, conectado, offset, jitter) ficam no RegistroEmissores, atualizado pela
// leitura antes da fila; o modelo só os copia no retrato.
public class Modelo {

    private static final Logger LOG = Logger.getLogger(Modelo.class.getName());

    // Medidas guardadas por MU, cerca de 2 MB cada. A 1 por 100 ms isso é 100 min;
    // em modo evento (1 por ms), 60 s. O teste de carga confirma o valor (TR-03, pendência do buffer).
    public static final int CAPACIDADE_POR_MU = 60_000;

    // Limite das listas, para a memória não crescer sem fim (RNF03).
    private static final int MAX_EVENTOS = 200;
    private static final int MAX_ALARMES = 200;
    private static final int MAX_CONDICOES = 200;

    private final TreeMap<Integer, BufferCircular> series = new TreeMap<>();
    private final Map<String, EventoProtecao> eventos = mapaLimitado(MAX_EVENTOS);
    private final Map<Integer, EstadoChave> chaves = new TreeMap<>();
    private final Map<String, AlarmeCep> alarmes = mapaLimitado(MAX_ALARMES);
    private final RegistroEmissores registro;
    private long recebidoEmAtual, recebidoNsAtual; // chegada do pacote sendo aplicado
    private final Map<Long, CondicaoAtendida> condicoes = mapaLimitado(MAX_CONDICOES);
    private long contadorCondicoes = 0;
    private long avisos104 = 0; // 104/1 aplicados desde o início (a lista guarda só os últimos)

    // Relatório 104/2 do Módulo 4 (v1.2): só o último vale, porque os contadores são acumulados.
    private RelatorioM4 relatorioM4;
    // (ts, totalOcorrencias) dos últimos relatórios, para a taxa de ocorrências por segundo.
    private final ArrayDeque<long[]> janelaTaxaM4 = new ArrayDeque<>();
    // Totais desde o início, para o contador de alarmes da tela (as listas são limitadas a 200).
    private long totalEventos = 0;
    private long totalF50 = 0;
    private long totalF51 = 0;
    private long totalAlarmes = 0;
    private static final long JANELA_TAXA_MS = 2000;
    private long relatoriosM4 = 0;
    private int reiniciosM4 = 0;
    private long intervaloMaxM4Ms = -1;
    private long ignorados = 0;
    private long recebidoNsMaisAntigo = 0; // RNF01: pacote mais antigo ainda não visto pela tela
    private long tsMaisAntigo = 0;

    // Quem enviou comandos (102/10, 100/11) e espera a resposta que chega pela 5300.
    private volatile OuvinteRespostas ouvinte;

    public Modelo(RegistroEmissores registro) {
        this.registro = registro;
    }

    public void setOuvinte(OuvinteRespostas ouvinte) {
        this.ouvinte = ouvinte;
    }

    // Aplica um pacote ao estado. Lança PacoteInvalidoException se faltar campo obrigatório.
    public synchronized void aplicar(Pacote p) throws PacoteInvalidoException {
        Cabecalho cab = p.cabecalho();

        // Duplicados já foram descartados pela leitura (RegistroEmissores), antes da fila.
        if (recebidoNsMaisAntigo == 0) {
            recebidoNsMaisAntigo = p.recebidoNs();
            tsMaisAntigo = cab.ts();
        }

        recebidoEmAtual = p.recebidoEm();
        recebidoNsAtual = p.recebidoNs();
        JsonNode c = p.corpo();
        switch (cab.tipo()) {
            case "1/1" -> { } // heartbeat: só atualiza o "visto por último", já feito acima
            case "99/1", "99/2" -> aplicarMedida(cab, c);
            case "101/1" -> aplicarProtecaoAtuou(cab, c);
            case "101/2" -> aplicarFimEvento(cab, c);
            case "102/1", "102/11" -> aplicarChave(cab, c);
            case "103/2" -> aplicarAlarme(cab, c);
            case "104/1" -> aplicarCondicao(cab, c);
            case "104/2" -> aplicarRelatorioM4(cab, c);
            case "100/12" -> aplicarRespostaMU(c);
            // tipo desconhecido, ou 103/1 (vai do 5b ao 5a e não deveria chegar aqui): ignora
            default -> ignorados++;
        }
    }

    private void aplicarMedida(Cabecalho cab, JsonNode c) throws PacoteInvalidoException {
        int idMU = Campos.inteiro(c, "idMU");
        Medida m = new Medida(cab.ts(),
                Campos.numero(c, "ia"), Campos.numero(c, "ib"), Campos.numero(c, "ic"),
                cab.tipo().equals("99/2"));
        series.computeIfAbsent(idMU, k -> new BufferCircular(CAPACIDADE_POR_MU)).adicionar(m);
    }

    private void aplicarProtecaoAtuou(Cabecalho cab, JsonNode c) throws PacoteInvalidoException {
        String idEvento = Campos.texto(c, "idEvento");
        long tsMedida = Campos.longoOpcional(c, "tsMedida", 0);
        if (tsMedida > 0 && !eventos.containsKey(idEvento)) {
            // Latência da proteção vista daqui: medida no M1 -> 101/1 chegando no M3.
            Latencias.PROTECAO.registrarMs(recebidoEmAtual - tsMedida);
        }
        EventoProtecao ev = new EventoProtecao(idEvento,
                Campos.inteiro(c, "idMU"),
                Campos.textoOpcional(c, "idAtivo", "?"),
                Campos.textoOpcional(c, "funcao", "?"),
                List.copyOf(Campos.listaTexto(c, "fases")),
                Campos.numeroOpcional(c, "correnteA", Double.NaN),
                cab.ts(), 0, tsMedida);
        if (!eventos.containsKey(idEvento)) {
            totalEventos++;
            if ("50".equals(ev.funcao())) {
                totalF50++;
            } else if ("51".equals(ev.funcao())) {
                totalF51++;
            }
        }
        eventos.put(idEvento, ev);
    }

    private void aplicarFimEvento(Cabecalho cab, JsonNode c) throws PacoteInvalidoException {
        String idEvento = Campos.texto(c, "idEvento");
        EventoProtecao ev = eventos.get(idEvento);
        if (ev == null) {
            LOG.info("101/2 de evento desconhecido: " + idEvento);
            return;
        }
        eventos.put(idEvento, ev.encerrar(cab.ts()));
    }

    private void aplicarChave(Cabecalho cab, JsonNode c) throws PacoteInvalidoException {
        int idChave = Campos.inteiro(c, "idChave");
        String estado = Campos.texto(c, "estado");
        EstadoChave anterior = chaves.get(idChave);
        // O 102/11 não traz idAtivo; reaproveita o do último 102/1.
        String idAtivo = Campos.textoOpcional(c, "idAtivo", anterior != null ? anterior.idAtivo() : "?");
        // modo é da v1.1: se faltar, mantém o anterior (ou NORMAL).
        String modo = Campos.textoOpcional(c, "modo", anterior != null ? anterior.modo() : "NORMAL");
        chaves.put(idChave, new EstadoChave(idChave, idAtivo, estado, modo, cab.tipo(), cab.ts(), recebidoNsAtual));

        OuvinteRespostas o = ouvinte;
        if (o != null && cab.tipo().equals("102/11")) {
            o.respostaChave(idChave, Campos.texto(c, "idComando"), Campos.textoOpcional(c, "resultado", "?"));
        }
    }

    private void aplicarCondicao(Cabecalho cab, JsonNode c) throws PacoteInvalidoException {
        CondicaoAtendida cond = new CondicaoAtendida(
                Campos.inteiro(c, "idCondicao"),
                Campos.textoOpcional(c, "descricao", "?"),
                Campos.textoOpcional(c, "tipoDisparo", "?"),
                Campos.textoOpcional(c, "moduloDisparo", "?"),
                (int) Campos.longoOpcional(c, "idOrigemDisparo", 0),
                Campos.longoOpcional(c, "seqDisparo", 0),
                cab.ts(),
                System.currentTimeMillis());
        condicoes.put(++contadorCondicoes, cond);
        avisos104++;
    }

    // 104/2 (v1.2): relatório periódico do Módulo 4. Cada um é uma fotografia completa e substitui
    // o anterior; nada é somado. Campo obrigatório faltando = pacote inválido (nada muda na tela).
    private void aplicarRelatorioM4(Cabecalho cab, JsonNode c) throws PacoteInvalidoException {
        int intervaloMs = (int) Campos.longoOpcional(c, "intervaloMs", 500);
        long pacotesRecebidos = naoNegativo(c, "pacotesRecebidos");
        long total = naoNegativo(c, "totalOcorrencias");
        int ativos = (int) naoNegativo(c, "emissoresAtivos");
        int perdidos = (int) naoNegativo(c, "emissoresPerdidos");
        List<ContagemIed> porIED = lerContagens(Campos.lista(c, "porIED"));
        List<CondicaoM4> conds = new ArrayList<>();
        for (JsonNode item : Campos.lista(c, "condicoes")) {
            conds.add(new CondicaoM4(
                    Campos.inteiro(item, "idCondicao"),
                    Campos.texto(item, "descricao"),
                    Campos.texto(item, "estado"),
                    naoNegativo(item, "ocorrencias"),
                    lerContagens(Campos.lista(item, "porIED"))));
        }

        RelatorioM4 anterior = relatorioM4;
        long intervaloUltimo = -1;
        if (anterior == null) {
            LOG.info("Primeiro 104/2 do Módulo 4: " + conds.size() + " condições, " + total + " ocorrências");
        } else {
            boolean reiniciou = cab.seq() < anterior.seq() || total < anterior.totalOcorrencias()
                    || pacotesRecebidos < anterior.pacotesRecebidos();
            if (reiniciou) {
                // Módulo 4 reiniciado: contadores voltaram a zero. Recomeça a taxa e o pior intervalo.
                reiniciosM4++;
                janelaTaxaM4.clear();
                intervaloMaxM4Ms = -1;
                LOG.info("Módulo 4 reiniciou: contadores do 104/2 voltaram a zero (total "
                        + anterior.totalOcorrencias() + " -> " + total + "), " + conds.size() + " condições agora");
            } else {
                intervaloUltimo = (recebidoNsAtual - anterior.recebidoNs()) / 1_000_000;
                intervaloMaxM4Ms = Math.max(intervaloMaxM4Ms, intervaloUltimo);
                if (intervaloUltimo > 3L * intervaloMs) {
                    LOG.warning("104/2 atrasado: " + intervaloUltimo + " ms desde o anterior (esperado " + intervaloMs + " ms)");
                }
            }
            if (!reiniciou) {
                registrarMudancasCondicoes(anterior.condicoes(), conds);
            }
        }

        long somaIed = 0;
        for (ContagemIed ci : porIED) {
            somaIed += ci.ocorrencias();
        }
        boolean confere = somaIed == total;
        if (!confere && (anterior == null || anterior.somaConfere())) {
            LOG.warning("104/2 inconsistente: soma de porIED = " + somaIed + ", totalOcorrencias = " + total);
        }

        // Taxa: diferença de totalOcorrencias nos últimos ~2 s (pelo ts do Módulo 4).
        janelaTaxaM4.addLast(new long[]{cab.ts(), total});
        while (janelaTaxaM4.size() > 2 && cab.ts() - janelaTaxaM4.peekFirst()[0] > JANELA_TAXA_MS) {
            janelaTaxaM4.pollFirst();
        }
        double taxa = Double.NaN;
        long[] primeiro = janelaTaxaM4.peekFirst();
        if (janelaTaxaM4.size() >= 2 && cab.ts() > primeiro[0]) {
            taxa = (total - primeiro[1]) * 1000.0 / (cab.ts() - primeiro[0]);
        }

        relatorioM4 = new RelatorioM4(cab.ts(), cab.seq(), recebidoEmAtual, recebidoNsAtual, intervaloMs,
                pacotesRecebidos, total, ativos, perdidos, List.copyOf(porIED), List.copyOf(conds),
                taxa, intervaloUltimo, intervaloMaxM4Ms, ++relatoriosM4, reiniciosM4, confere);
    }

    // Loga só o que muda (condição nova, removida ou com outro estado): o 104/2 chega a 2 por segundo.
    private static void registrarMudancasCondicoes(List<CondicaoM4> antes, List<CondicaoM4> agora) {
        Map<Integer, CondicaoM4> mapaAntes = new LinkedHashMap<>();
        for (CondicaoM4 c : antes) {
            mapaAntes.put(c.idCondicao(), c);
        }
        for (CondicaoM4 c : agora) {
            CondicaoM4 a = mapaAntes.remove(c.idCondicao());
            if (a == null) {
                LOG.info("Módulo 4: condição " + c.idCondicao() + " nova (" + c.descricao() + "), " + c.estado());
            } else if (!a.estado().equals(c.estado())) {
                Level nivel = c.emFalha() ? Level.WARNING : Level.INFO;
                LOG.log(nivel, "Módulo 4: condição " + c.idCondicao() + " (" + c.descricao() + ") "
                        + a.estado() + " -> " + c.estado());
            }
        }
        for (CondicaoM4 c : mapaAntes.values()) {
            LOG.info("Módulo 4: condição " + c.idCondicao() + " removida (" + c.descricao() + ")");
        }
    }

    private static List<ContagemIed> lerContagens(JsonNode lista) throws PacoteInvalidoException {
        List<ContagemIed> r = new ArrayList<>(lista.size());
        for (JsonNode item : lista) {
            r.add(new ContagemIed(Campos.texto(item, "chaveIED"), naoNegativo(item, "ocorrencias")));
        }
        return r;
    }

    private static long naoNegativo(JsonNode c, String campo) throws PacoteInvalidoException {
        long v = Campos.longo(c, campo);
        if (v < 0) {
            throw new PacoteInvalidoException("campo '" + campo + "' negativo: " + v);
        }
        return v;
    }

    private void aplicarRespostaMU(JsonNode c) throws PacoteInvalidoException {
        OuvinteRespostas o = ouvinte;
        if (o != null) {
            o.respostaMU(Campos.inteiro(c, "idMU"), Campos.inteiro(c, "idRequisicao"),
                    c.path("aceito").asBoolean(false), Campos.textoOpcional(c, "motivo", ""));
        }
    }

    private void aplicarAlarme(Cabecalho cab, JsonNode c) throws PacoteInvalidoException {
        String idAlarme = Campos.texto(c, "idAlarme");
        String regra = Campos.texto(c, "regra");

        // Fim de alarme (v1.1): marca o alarme de origem como encerrado.
        String idOrigem = Campos.textoOpcional(c, "idAlarmeOrigem", null);
        if (idOrigem != null) {
            AlarmeCep origem = alarmes.get(idOrigem);
            if (origem != null) {
                alarmes.put(idOrigem, origem.marcarEncerrado());
            }
            return;
        }

        List<Integer> casas = Campos.listaInteiro(c, "casasAfetadas");
        AlarmeCep anterior = alarmes.get(idAlarme);
        if (anterior != null) {
            // Crescimento (v1.1): une as casas e fica com os demais campos do maior seq.
            Set<Integer> uniao = new LinkedHashSet<>(anterior.casasAfetadas());
            uniao.addAll(casas);
            casas = new ArrayList<>(uniao);
            if (cab.seq() < anterior.seq()) {
                alarmes.put(idAlarme, new AlarmeCep(idAlarme, anterior.regra(), anterior.codigoEvento(),
                        anterior.quantidadeEventos(), List.copyOf(casas), anterior.quadra(), anterior.causa(),
                        anterior.tsInicio(), anterior.tsFim(), anterior.seq(), anterior.encerrado()));
                return;
            }
        }
        if (anterior == null) {
            totalAlarmes++;
        }
        alarmes.put(idAlarme, new AlarmeCep(idAlarme, regra,
                Campos.inteiro(c, "codigoEvento"),
                Campos.inteiro(c, "quantidadeEventos"),
                List.copyOf(casas),
                Campos.textoOpcional(c, "quadra", "-"),
                causa(c),
                Campos.longoOpcional(c, "tsInicio", cab.ts()),
                Campos.longoOpcional(c, "tsFim", cab.ts()),
                cab.seq(),
                anterior != null && anterior.encerrado()));
    }

    // Causa raiz do alarme R3 do CEP: nivelCausa + idCausa (ex. "transformador T-00537").
    // Campos opcionais: sem idCausa (alarme R1) fica "-". idTransformador, idAlimentador e
    // alarmesFilhos não são exibidos.
    private static String causa(JsonNode c) throws PacoteInvalidoException {
        String id = Campos.textoOpcional(c, "idCausa", "").trim();
        if (id.isEmpty()) {
            return "-";
        }
        String nivel = Campos.textoOpcional(c, "nivelCausa", "").trim();
        return nivel.isEmpty() ? id : nivel + " " + id;
    }

    // Tira uma cópia de tudo, menos das séries: só a do MU que a tela mostra (muDaTela) e só os
    // últimos janelaMs. Copiar todos os buffers a cada 50 ms custaria megabytes por tique.
    // Se muDaTela for null ou desconhecido, usa o primeiro MU que tiver medidas.
    public synchronized Retrato retrato(Integer muDaTela, long janelaMs) {
        long agora = System.currentTimeMillis();
        long agoraNs = System.nanoTime();

        Serie serie = null;
        if (!series.isEmpty()) {
            int mu = muDaTela != null && series.containsKey(muDaTela) ? muDaTela : series.firstKey();
            BufferCircular buf = series.get(mu);
            // Borda direita do gráfico = agora (ou a última medida, se o relógio do MU estiver adiantado).
            long fim = Math.max(agora, buf.ultimoTs());
            serie = buf.copiarJanela(mu, fim - janelaMs, fim);
        }

        List<Emissor> listaEmissores = registro.retrato(agoraNs);

        long recebido = recebidoNsMaisAntigo;
        long tsAntigo = tsMaisAntigo;
        recebidoNsMaisAntigo = 0; // só a tela chama retrato(): zera para o próximo tique
        tsMaisAntigo = 0;
        return new Retrato(agora, agoraNs, List.copyOf(series.keySet()), serie,
                List.copyOf(eventos.values()),
                List.copyOf(chaves.values()),
                List.copyOf(alarmes.values()),
                listaEmissores,
                ignorados,
                List.copyOf(condicoes.values()),
                avisos104,
                relatorioM4,
                recebido, tsAntigo,
                new Retrato.Contadores(totalEventos, totalF50, totalF51, totalAlarmes));
    }

    // LinkedHashMap que descarta o item mais antigo quando passa do limite.
    private static <K, V> Map<K, V> mapaLimitado(int limite) {
        return new LinkedHashMap<>() {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> maisAntigo) {
                return size() > limite;
            }
        };
    }
}
