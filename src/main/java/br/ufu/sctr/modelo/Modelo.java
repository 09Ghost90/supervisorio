package br.ufu.sctr.modelo;

import br.ufu.sctr.pacote.Cabecalho;
import br.ufu.sctr.pacote.Campos;
import br.ufu.sctr.pacote.Pacote;
import br.ufu.sctr.pacote.PacoteInvalidoException;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.logging.Logger;

// Estado do sistema em memória (TR-03, bloco "Estado do sistema").
// Só a thread do modelo chama aplicar(); a tela chama retrato(). Os dois são synchronized,
// então nunca rodam ao mesmo tempo e a tela nunca vê um estado pela metade.
public class Modelo {

    private static final Logger LOG = Logger.getLogger(Modelo.class.getName());

    // Contrato, seção 3: 3 s sem nenhum pacote = emissor desconectado.
    public static final long TIMEOUT_EMISSOR_MS = 3000;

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
    private final Map<String, EstadoEmissor> emissores = new TreeMap<>();
    private final Map<Long, CondicaoAtendida> condicoes = mapaLimitado(MAX_CONDICOES);
    private long contadorCondicoes = 0;
    private long ignorados = 0;
    private long recebidoMaisAntigo = 0;   // RNF01: pacote mais antigo ainda não visto pela tela

    // Quem enviou comandos (102/10, 100/11) e espera a resposta que chega pela 5300.
    private volatile OuvinteRespostas ouvinte;

    public void setOuvinte(OuvinteRespostas ouvinte) {
        this.ouvinte = ouvinte;
    }

    // Dados internos de um emissor; mutável porque só o modelo mexe nele.
    private static class EstadoEmissor {
        final String modulo;
        final int idOrigem;
        long ultimoRecebimento;
        long ultimoSeq = -1;
        long perdidos;
        long duplicados;

        EstadoEmissor(String modulo, int idOrigem) {
            this.modulo = modulo;
            this.idOrigem = idOrigem;
        }
    }

    // Aplica um pacote ao estado. Lança PacoteInvalidoException se faltar campo obrigatório.
    public synchronized void aplicar(Pacote p) throws PacoteInvalidoException {
        Cabecalho cab = p.cabecalho();

        if (!registrarEmissor(cab, p.recebidoEm())) {
            return; // duplicado: processa uma única vez (Contrato, seção 8)
        }

        if (recebidoMaisAntigo == 0) {
            recebidoMaisAntigo = p.recebidoEm();
        }

        JsonNode c = p.corpo();
        switch (cab.tipo()) {
            case "1/1" -> { } // heartbeat: só atualiza o "visto por último", já feito acima
            case "99/1", "99/2" -> aplicarMedida(cab, c);
            case "101/1" -> aplicarProtecaoAtuou(cab, c);
            case "101/2" -> aplicarFimEvento(cab, c);
            case "102/1", "102/11" -> aplicarChave(cab, c);
            case "103/2" -> aplicarAlarme(cab, c);
            case "104/1" -> aplicarCondicao(cab, c);
            case "100/12" -> aplicarRespostaMU(c);
            // tipo desconhecido, ou 103/1 (vai do 5b ao 5a e não deveria chegar aqui): ignora
            default -> ignorados++;
        }
    }

    // Atualiza o emissor e devolve false se o pacote for repetido.
    private boolean registrarEmissor(Cabecalho cab, long recebidoEm) {
        String chave = cab.modulo() + ":" + cab.idOrigem();
        EstadoEmissor e = emissores.computeIfAbsent(chave,
                k -> new EstadoEmissor(cab.modulo(), cab.idOrigem()));
        e.ultimoRecebimento = recebidoEm;

        long seq = cab.seq();
        if (e.ultimoSeq >= 0) {
            if (seq == e.ultimoSeq) {
                e.duplicados++;
                return false;
            }
            if (seq < e.ultimoSeq) {
                // seq voltou: o emissor reiniciou. Recomeça a contagem a partir daqui.
                LOG.info("Emissor " + chave + " reiniciou o seq (" + e.ultimoSeq + " -> " + seq + ")");
            } else if (seq > e.ultimoSeq + 1) {
                e.perdidos += seq - e.ultimoSeq - 1; // lacuna no seq = pacotes perdidos
            }
        }
        e.ultimoSeq = seq;
        return true;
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
        EventoProtecao ev = new EventoProtecao(idEvento,
                Campos.inteiro(c, "idMU"),
                Campos.textoOpcional(c, "idAtivo", "?"),
                Campos.textoOpcional(c, "funcao", "?"),
                List.copyOf(Campos.listaTexto(c, "fases")),
                Campos.numeroOpcional(c, "correnteA", Double.NaN),
                cab.ts(), 0);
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
        chaves.put(idChave, new EstadoChave(idChave, idAtivo, estado, modo, cab.tipo(), cab.ts()));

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
                cab.ts());
        condicoes.put(++contadorCondicoes, cond);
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
                        anterior.quantidadeEventos(), List.copyOf(casas), anterior.quadra(),
                        anterior.tsInicio(), anterior.tsFim(), anterior.seq(), anterior.encerrado()));
                return;
            }
        }
        alarmes.put(idAlarme, new AlarmeCep(idAlarme, regra,
                Campos.inteiro(c, "codigoEvento"),
                Campos.inteiro(c, "quantidadeEventos"),
                List.copyOf(casas),
                Campos.textoOpcional(c, "quadra", "-"),
                Campos.longoOpcional(c, "tsInicio", cab.ts()),
                Campos.longoOpcional(c, "tsFim", cab.ts()),
                cab.seq(),
                anterior != null && anterior.encerrado()));
    }

    // Tira uma cópia de tudo, menos das séries: só a do MU que a tela mostra (muDaTela) e só os
    // últimos janelaMs. Copiar todos os buffers a cada 50 ms custaria megabytes por tique.
    // Se muDaTela for null ou desconhecido, usa o primeiro MU que tiver medidas.
    public synchronized Retrato retrato(Integer muDaTela, long janelaMs) {
        long agora = System.currentTimeMillis();

        Serie serie = null;
        if (!series.isEmpty()) {
            int mu = muDaTela != null && series.containsKey(muDaTela) ? muDaTela : series.firstKey();
            BufferCircular buf = series.get(mu);
            // Borda direita do gráfico = agora (ou a última medida, se o relógio do MU estiver adiantado).
            long fim = Math.max(agora, buf.ultimoTs());
            serie = buf.copiarJanela(mu, fim - janelaMs, fim);
        }

        List<Emissor> listaEmissores = new ArrayList<>();
        for (EstadoEmissor e : emissores.values()) {
            boolean conectado = agora - e.ultimoRecebimento <= TIMEOUT_EMISSOR_MS;
            listaEmissores.add(new Emissor(e.modulo, e.idOrigem, e.ultimoRecebimento,
                    e.ultimoSeq, e.perdidos, e.duplicados, conectado));
        }

        return new Retrato(agora, List.copyOf(series.keySet()), serie,
                List.copyOf(eventos.values()),
                List.copyOf(chaves.values()),
                List.copyOf(alarmes.values()),
                listaEmissores,
                ignorados,
                List.copyOf(condicoes.values()),
                lerEZerarRecebido());
    }

    // Só a tela pode chamar retrato(), porque ele zera o recebidoMaisAntigo.
    private long lerEZerarRecebido() {
        long r = recebidoMaisAntigo;
        recebidoMaisAntigo = 0;
        return r;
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
