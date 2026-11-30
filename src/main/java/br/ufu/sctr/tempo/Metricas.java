package br.ufu.sctr.tempo;

import br.ufu.sctr.modelo.RegistroEmissores;
import br.ufu.sctr.rede.ContadorErros;
import br.ufu.sctr.rede.FilaDupla;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

// Medição de tempo real do Módulo 3. Roda numa thread de prioridade baixa:
//  - a cada 100 ms: amostra o tamanho das duas filas;
//  - a cada 1 s: fecha a taxa de ativação das tarefas e monta o painel que a tela mostra;
//  - a cada 10 s: grava uma linha no log com a janela e reescreve logs/tempo-real.md, o
//    relatório acumulado (sem os 10 s de aquecimento do JIT) para copiar no TR-03.
public class Metricas {

    private static final Logger LOG = Logger.getLogger(Metricas.class.getName());
    public static final Path RELATORIO = Path.of("logs", "tempo-real.md");

    public record LinhaTarefa(String nome, String ativacao, double periodoMs, double deadlineMs, int prioridade,
                              double cMedioUs, long cP99Us, long cMaxUs, long rMaxUs, long taxaMax,
                              double utilizacao, double utilizacaoP99, long acimaDoDeadline) {
    }

    public record LinhaLatencia(String nome, double limiteMs, Histograma.Resumo resumo) {
    }

    public record Painel(List<LinhaTarefa> tarefas, List<LinhaLatencia> latencias, double utilizacaoTotal,
                         double utilizacaoTotalP99, int maiorFilaEventos, int maiorFilaMedidas) {
        public static final Painel VAZIO = new Painel(List.of(), List.of(), 0, 0, 0, 0);
    }

    private final FilaDupla fila;
    private final RegistroEmissores registro;
    private final ContadorErros erros;
    private final Watchdog watchdog;
    private final long inicioMs = System.currentTimeMillis();

    private int maiorEventosJanela, maiorMedidasJanela, maiorEventos, maiorMedidas;
    private volatile Painel painel = Painel.VAZIO;

    public Metricas(FilaDupla fila, RegistroEmissores registro, ContadorErros erros, Watchdog watchdog) {
        this.fila = fila;
        this.registro = registro;
        this.erros = erros;
        this.watchdog = watchdog;
    }

    public void iniciar() {
        ScheduledExecutorService s = Executors.newSingleThreadScheduledExecutor(
                r -> Prioridades.thread(r, "metricas", Prioridades.METRICAS));
        s.scheduleAtFixedRate(this::amostrarFilas, 100, 100, TimeUnit.MILLISECONDS);
        s.scheduleAtFixedRate(this::porSegundo, 1, 1, TimeUnit.SECONDS);
        s.scheduleAtFixedRate(this::registrar, 10, 10, TimeUnit.SECONDS);
    }

    public Painel painel() {
        return painel;
    }

    private synchronized void amostrarFilas() {
        long t0 = Tarefas.METRICAS.inicio();
        int e = fila.tamanhoEventos();
        int m = fila.tamanhoMedidas();
        maiorEventosJanela = Math.max(maiorEventosJanela, e);
        maiorMedidasJanela = Math.max(maiorMedidasJanela, m);
        if (!Estatistica.aquecendo()) {
            maiorEventos = Math.max(maiorEventos, e);
            maiorMedidas = Math.max(maiorMedidas, m);
        }
        Tarefas.METRICAS.fim(t0);
    }

    private synchronized void porSegundo() {
        for (Tarefa t : Tarefas.TODAS) {
            t.rolarSegundo();
        }
        List<LinhaTarefa> linhas = new ArrayList<>();
        for (Tarefa t : Tarefas.TODAS) {
            Histograma.Resumo c = t.execucao().acumulado();
            Histograma.Resumo r = t.resposta().acumulado();
            linhas.add(new LinhaTarefa(t.nome(), t.ativacao() == Tarefa.Ativacao.PERIODICA ? "periódica" : "esporádica",
                    t.periodoMs(), t.deadlineMs(), t.prioridade(), c.mediaUs(), c.p99Us(), c.maxUs(), r.maxUs(),
                    t.taxaMaxPorSegundo(), t.utilizacao(), t.utilizacaoP99(), r.acimaDoLimite()));
        }
        List<LinhaLatencia> lat = new ArrayList<>();
        for (Estatistica e : Latencias.TODAS) {
            lat.add(new LinhaLatencia(e.nome(), e.limiteMs(), e.acumulado()));
        }
        painel = new Painel(List.copyOf(linhas), List.copyOf(lat), Tarefas.utilizacaoTotal(),
                Tarefas.utilizacaoTotalP99(), maiorEventos, maiorMedidas);
    }

    // Linha de log da janela de 10 s (o histórico fica no arquivo de log).
    private synchronized void registrar() {
        registro.fecharJanela();
        StringBuilder sb = new StringBuilder("METRICAS 10s");
        if (Estatistica.aquecendo()) {
            sb.append(" (aquecimento do JIT)");
        }
        for (Estatistica e : List.of(Latencias.TELA, Latencias.FIM_A_FIM, Latencias.ESPERA_EVENTOS,
                Latencias.ESPERA_MEDIDAS, Latencias.PERIODO_TIQUE)) {
            Histograma.Resumo r = e.fecharJanela();
            sb.append(String.format(Locale.ROOT, " | %s: n=%d p99=%.1f max=%.1f ms", curto(e.nome()), r.n(), r.p99Ms(), r.maxMs()));
        }
        for (Estatistica e : List.of(Latencias.COMANDO, Latencias.PROTECAO, Latencias.PAUSA_GC)) {
            e.fecharJanela();
        }
        for (Tarefa t : Tarefas.TODAS) {
            t.execucao().fecharJanela();
            t.resposta().fecharJanela();
        }
        Runtime rt = Runtime.getRuntime();
        sb.append(String.format(Locale.ROOT, " | filas max: eventos=%d medidas=%d | U=%.3f | memoria=%d MB",
                maiorEventosJanela, maiorMedidasJanela, Tarefas.utilizacaoTotal(),
                (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)));
        maiorEventosJanela = 0;
        maiorMedidasJanela = 0;
        LOG.info(sb.toString());
        gravarRelatorio();
    }

    private static String curto(String nome) {
        int i = nome.indexOf(' ');
        return i < 0 ? nome : nome.substring(0, Math.min(nome.length(), 22));
    }

    // Relatório acumulado em Markdown, pronto para colar no TR-03.
    public synchronized void gravarRelatorio() {
        porSegundo();
        Painel p = painel;
        StringBuilder sb = new StringBuilder();
        sb.append("# Medição de tempo real - Módulo 3\n\n");
        sb.append("Gerado em ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")))
                .append(String.format(Locale.ROOT, ", %.0f s de execução. ", (System.currentTimeMillis() - inicioMs) / 1000.0))
                .append("Valores acumulados depois dos 10 s de aquecimento do JIT.\n\n");
        sb.append("- JVM: ").append(System.getProperty("java.vm.name")).append(' ').append(System.getProperty("java.version"))
                .append(", coletores: ").append(MonitorGc.coletores()).append('\n');
        sb.append("- Opções da JVM: ").append(String.join(" ", ManagementFactory.getRuntimeMXBean().getInputArguments()
                .stream().filter(a -> a.startsWith("-X") || a.startsWith("-XX")).toList())).append('\n');
        sb.append("- Núcleos: ").append(Runtime.getRuntime().availableProcessors()).append("\n\n");

        sb.append("## Modelo de tarefas\n\n");
        sb.append("C = tempo de CPU da ativação (ThreadMXBean); R = tempo de resposta de relógio (System.nanoTime), ")
                .append("que inclui preempções. Taxa máx = maior número de ativações em 1 s (para as esporádicas, 1/Tmin real).\n\n");
        sb.append("| Tarefa | Ativação | T ou Tmin (ms) | D (ms) | Prio | C médio (µs) | C p99 (µs) | C máx (µs) | R máx (µs) | Taxa máx (/s) | U (Cmáx) | U (Cp99) | R > D |\n");
        sb.append("|---|---|---|---|---|---|---|---|---|---|---|---|---|\n");
        for (LinhaTarefa t : p.tarefas()) {
            sb.append(String.format(Locale.ROOT, "| %s | %s | %.0f | %.0f | %d | %.1f | %d | %d | %d | %d | %.4f | %.4f | %d |\n",
                    t.nome(), t.ativacao(), t.periodoMs(), t.deadlineMs(), t.prioridade(), t.cMedioUs(), t.cP99Us(),
                    t.cMaxUs(), t.rMaxUs(), t.taxaMax(), t.utilizacao(), t.utilizacaoP99(), t.acimaDoDeadline()));
        }
        int nucleos = Runtime.getRuntime().availableProcessors();
        sb.append(String.format(Locale.ROOT, "\n**U total = Σ Cmáx/T = %.4f** (pior caso: toda ativação gasta o C máximo). "
                        + "Com o C p99: U = %.4f. Limite com %d núcleos: %d (com 1 núcleo, U ≤ 1).\n\n",
                p.utilizacaoTotal(), p.utilizacaoTotalP99(), nucleos, nucleos));

        sb.append("## Latências\n\n");
        sb.append("| Grandeza | n | Média (ms) | p95 (ms) | p99 (ms) | Máx (ms) | Meta (ms) | Acima da meta |\n");
        sb.append("|---|---|---|---|---|---|---|---|\n");
        for (LinhaLatencia l : p.latencias()) {
            Histograma.Resumo r = l.resumo();
            sb.append(String.format(Locale.ROOT, "| %s | %d | %.2f | %.2f | %.2f | %.2f | %.0f | %d |\n",
                    l.nome(), r.n(), r.mediaMs(), r.p95Ms(), r.p99Ms(), r.maxMs(), l.limiteMs(), r.acimaDoLimite()));
        }

        sb.append("\n## Filas, descartes e watchdog\n\n");
        sb.append(String.format(Locale.ROOT, "- Maior ocupação: eventos %d/%d, medidas %d/%d\n",
                p.maiorFilaEventos(), fila.capacidadeEventos(), p.maiorFilaMedidas(), fila.capacidadeMedidas()));
        sb.append(String.format(Locale.ROOT, "- Medidas descartadas (fila cheia): %d; eventos descartados: %d; pacotes inválidos: %d\n",
                erros.medidasDescartadas(), erros.eventosDescartados(), erros.invalidos()));
        sb.append(String.format(Locale.ROOT, "- Watchdog: situação %s, reinícios do modelo %d, travas da tela %d (pior %d ms)\n",
                watchdog.situacao(), watchdog.reinicios(), watchdog.travasTela(), watchdog.piorTravaTelaMs()));
        try {
            Files.createDirectories(RELATORIO.getParent());
            Files.writeString(RELATORIO, sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.warning("Não foi possível gravar " + RELATORIO + ": " + e.getMessage());
        }
    }
}
