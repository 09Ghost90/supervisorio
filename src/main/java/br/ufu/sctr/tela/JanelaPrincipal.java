package br.ufu.sctr.tela;

import br.ufu.sctr.controle.Controlador;
import br.ufu.sctr.modelo.AlarmeCep;
import br.ufu.sctr.modelo.CondicaoAtendida;
import br.ufu.sctr.modelo.Emissor;
import br.ufu.sctr.modelo.EventoProtecao;
import br.ufu.sctr.modelo.Modelo;
import br.ufu.sctr.modelo.Retrato;
import br.ufu.sctr.rede.ContadorErros;
import br.ufu.sctr.rede.FilaDupla;
import br.ufu.sctr.rede.GerenciadorComandos;
import br.ufu.sctr.rede.GerenciadorParametros;
import br.ufu.sctr.tempo.Histograma;
import br.ufu.sctr.tempo.Latencias;
import br.ufu.sctr.tempo.Metricas;
import br.ufu.sctr.tempo.Tarefas;
import br.ufu.sctr.tempo.Watchdog;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

// Tela única do supervisório, com as 5 áreas da Tabela 2.4.2.1 do TR-03.
// Tudo aqui roda na thread da interface (EDT). A tela só lê o retrato; nunca a rede.
public class JanelaPrincipal extends JFrame {

    // Período do redesenho: 50 ms = 20 quadros/s, folga grande para os 200 ms do RNF01.
    // O tique é a tarefa periódica τ3 (T = D = 50 ms); o desenho do gráfico é a τ4.
    private static final int TIQUE_MS = 50;

    private final Modelo modelo;
    private final ContadorErros erros;
    private final FilaDupla fila;
    private final Controlador controlador;
    private final GerenciadorParametros parametros;
    private final Metricas metricas;
    private final Watchdog watchdog;
    private long ultimoTiqueNs = 0;

    // Faixa vermelha "DADOS CONGELADOS" (watchdog). Escondida enquanto está tudo bem.
    private final JLabel faixaWatchdog = new JLabel();

    // (1) Barra de controle
    private final JButton btnIniciar = new JButton("Iniciar");
    private final JButton btnParar = new JButton("Parar");
    private final JLabel lblEstado = new JLabel();
    private final JButton btnConexoes = new JButton("Conexões…");
    private final JLabel lblConexaoMU = new JLabel();
    private final JLabel lblConexaoChaves = new JLabel();
    private final GerenciadorComandos comandos;

    // (2) Gráfico de corrente do MU selecionado (etapa 8)
    private static final String[] JANELAS = {"10 s", "30 s", "1 min", "5 min", "10 min"};
    private static final long[] JANELAS_MS = {10_000, 30_000, 60_000, 300_000, 600_000};
    private final JComboBox<Integer> seletorMU = new JComboBox<>();
    private final JComboBox<String> seletorJanela = new JComboBox<>(JANELAS);
    private final JButton btnParametrizar = new JButton("Parametrizar MU");
    private final GraficoCorrente grafico = new GraficoCorrente();
    private final JLabel lblSerie = new JLabel(" ");

    // (3) Eventos de proteção, relatório do Módulo 4 (104/2) e avisos do Módulo 4 (104/1)
    private final PainelModulo4 painelModulo4 = new PainelModulo4();

    private final PainelTabela<EventoProtecao> painelEventos = new PainelTabela<>(null, List.of(
            new TabelaLinhas.Coluna<>("Situação", ev -> ev.ativo() ? "ATIVO" : "encerrado"),
            new TabelaLinhas.Coluna<>("Causa (tsMedida)", ev -> Formatos.hora(ev.tsCausa())),
            new TabelaLinhas.Coluna<>("Detecção", ev -> ev.deteccaoMs() < 0 ? "-" : ev.deteccaoMs() + " ms"),
            new TabelaLinhas.Coluna<>("MU", EventoProtecao::idMU),
            new TabelaLinhas.Coluna<>("Ativo", EventoProtecao::idAtivo),
            new TabelaLinhas.Coluna<>("Função", EventoProtecao::funcao),
            new TabelaLinhas.Coluna<>("Fases", ev -> String.join(",", ev.fases())),
            new TabelaLinhas.Coluna<>("Id", EventoProtecao::idEvento)
    ), ev -> ev.ativo() ? new Color[]{Cores.ALARME_FUNDO, Cores.ALARME_TEXTO} // P1: a proteção atuou (F50 ou F51)
            : new Color[]{Cores.INATIVO_FUNDO, Cores.INATIVO_TEXTO});

    private final PainelTabela<CondicaoAtendida> painelCondicoes = new PainelTabela<>(null, List.of(
            new TabelaLinhas.Coluna<>("Situação", c -> c.ativo(System.currentTimeMillis()) ? "ATIVO" : "encerrado"),
            new TabelaLinhas.Coluna<>("Hora", c -> Formatos.hora(c.ts())),
            new TabelaLinhas.Coluna<>("Condição", CondicaoAtendida::idCondicao),
            new TabelaLinhas.Coluna<>("Descrição", CondicaoAtendida::descricao),
            new TabelaLinhas.Coluna<>("Disparo", c -> c.tipoDisparo() + " de " + c.moduloDisparo() + ":"
                    + c.idOrigemDisparo() + " seq " + c.seqDisparo())
    ), c -> c.ativo(System.currentTimeMillis())
            ? new Color[]{Cores.PRIORIDADE2_FUNDO, Cores.PRIORIDADE2_TEXTO} // P2: condição anormal, sem trip
            : new Color[]{Cores.INATIVO_FUNDO, Cores.INATIVO_TEXTO});      // 2 s sem novo 104/1: encerrado

    private JTabbedPane abasEventos;
    private String tituloEventos = "";
    private long avisosAtivosAntes = -1;
    private String tituloAlarmes = "";

    // (4) Chaves, com o comando manual
    private final PainelChaves painelChaves;

    // (5) Alarmes do CEP
    private final PainelTabela<AlarmeCep> painelAlarmes = new PainelTabela<>("(5) Alarmes do CEP", List.of(
            new TabelaLinhas.Coluna<>("Situação", a -> a.encerrado() ? "encerrado" : "ABERTO"),
            new TabelaLinhas.Coluna<>("Quadra", AlarmeCep::quadra),
            new TabelaLinhas.Coluna<>("Causa", AlarmeCep::causa),
            new TabelaLinhas.Coluna<>("Código", AlarmeCep::codigoEvento),
            new TabelaLinhas.Coluna<>("Eventos", AlarmeCep::quantidadeEventos),
            new TabelaLinhas.Coluna<>("Casas", a -> a.casasAfetadas().size()),
            new TabelaLinhas.Coluna<>("Desde", a -> Formatos.hora(a.tsInicio())),
            new TabelaLinhas.Coluna<>("Id", AlarmeCep::idAlarme)
    ), a -> a.encerrado() ? new Color[]{Cores.INATIVO_FUNDO, Cores.INATIVO_TEXTO}
            : new Color[]{Cores.ALARME_FUNDO, Cores.ALARME_TEXTO});

    // Rodapé: emissores (com qualidade temporal), tarefas e latências
    private final PainelTabela<Emissor> painelEmissores = new PainelTabela<>(null, List.of(
            new TabelaLinhas.Coluna<>("Módulo", Emissor::modulo),
            new TabelaLinhas.Coluna<>("Id", Emissor::idOrigem),
            new TabelaLinhas.Coluna<>("Situação", e -> e.conectado() ? "conectado"
                    : "DESCONECTADO desde " + Formatos.hora(e.ultimoRecebimento())),
            new TabelaLinhas.Coluna<>("Idade", e -> Formatos.idade(e.idadeMs())),
            new TabelaLinhas.Coluna<>("Último seq", Emissor::ultimoSeq),
            new TabelaLinhas.Coluna<>("Perdidos (rede)", Emissor::perdidos),
            new TabelaLinhas.Coluna<>("Descart. fila", Emissor::descartadosFila),
            new TabelaLinhas.Coluna<>("Duplicados", Emissor::duplicados),
            new TabelaLinhas.Coluna<>("Δ relógio (ms)", e -> e.offsetMs() == null ? "-"
                    : e.offsetMs() + (e.offsetAlto() ? "  VERIFICAR NTP" : "")),
            new TabelaLinhas.Coluna<>("Intervalo 99/1 méd/máx (ms)", e -> Double.isNaN(e.intervaloMedioMs()) ? "-"
                    : String.format(Locale.ROOT, "%.1f / %.1f", e.intervaloMedioMs(), e.intervaloMaxMs())),
            new TabelaLinhas.Coluna<>("Jitter σ (ms)", e -> Double.isNaN(e.jitterMs()) ? "-"
                    : String.format(Locale.ROOT, "%.2f", e.jitterMs()))
    ), e -> !e.conectado() ? new Color[]{Cores.INATIVO_FUNDO, Cores.INATIVO_TEXTO}
            : e.offsetAlto() || e.intervaloAlto() ? new Color[]{Cores.ATENCAO_FUNDO, Cores.ATENCAO_TEXTO} : null);

    private final PainelTabela<Metricas.LinhaTarefa> painelTarefas = new PainelTabela<>(null, List.of(
            new TabelaLinhas.Coluna<>("Tarefa", Metricas.LinhaTarefa::nome),
            new TabelaLinhas.Coluna<>("Ativação", Metricas.LinhaTarefa::ativacao),
            new TabelaLinhas.Coluna<>("T (ms)", t -> Formatos.ms(t.periodoMs())),
            new TabelaLinhas.Coluna<>("D (ms)", t -> Formatos.ms(t.deadlineMs())),
            new TabelaLinhas.Coluna<>("Prio", Metricas.LinhaTarefa::prioridade),
            new TabelaLinhas.Coluna<>("C médio (µs)", t -> String.format(Locale.ROOT, "%.1f", t.cMedioUs())),
            new TabelaLinhas.Coluna<>("C p99 (µs)", Metricas.LinhaTarefa::cP99Us),
            new TabelaLinhas.Coluna<>("C máx (µs)", Metricas.LinhaTarefa::cMaxUs),
            new TabelaLinhas.Coluna<>("R máx (µs)", Metricas.LinhaTarefa::rMaxUs),
            new TabelaLinhas.Coluna<>("Taxa máx (/s)", Metricas.LinhaTarefa::taxaMax),
            new TabelaLinhas.Coluna<>("U real", t -> String.format(Locale.ROOT, "%.4f", t.utilizacaoReal())),
            new TabelaLinhas.Coluna<>("U Cp99", t -> String.format(Locale.ROOT, "%.4f", t.utilizacaoP99())),
            new TabelaLinhas.Coluna<>("U Cmáx", t -> String.format(Locale.ROOT, "%.4f", t.utilizacao())),
            new TabelaLinhas.Coluna<>("R > D", Metricas.LinhaTarefa::acimaDoDeadline),
            new TabelaLinhas.Coluna<>("Pior C em", t -> t.piorQuandoMs() == 0 ? "-"
                    : (t.piorContexto() == null ? "" : t.piorContexto() + " ") + Formatos.hora(t.piorQuandoMs()))
    ), t -> t.acimaDoDeadline() > 0 ? new Color[]{Cores.ATENCAO_FUNDO, Cores.ATENCAO_TEXTO} : null);

    private final PainelTabela<Metricas.LinhaLatencia> painelLatencias = new PainelTabela<>(null, List.of(
            new TabelaLinhas.Coluna<>("Grandeza", Metricas.LinhaLatencia::nome),
            new TabelaLinhas.Coluna<>("n", l -> l.resumo().n()),
            new TabelaLinhas.Coluna<>("Média (ms)", l -> String.format(Locale.ROOT, "%.2f", l.resumo().mediaMs())),
            new TabelaLinhas.Coluna<>("p95 (ms)", l -> String.format(Locale.ROOT, "%.2f", l.resumo().p95Ms())),
            new TabelaLinhas.Coluna<>("p99 (ms)", l -> String.format(Locale.ROOT, "%.2f", l.resumo().p99Ms())),
            new TabelaLinhas.Coluna<>("Máx (ms)", l -> String.format(Locale.ROOT, "%.2f", l.resumo().maxMs())),
            new TabelaLinhas.Coluna<>("Meta (ms)", l -> Formatos.ms(l.limiteMs())),
            new TabelaLinhas.Coluna<>("Acima da meta", l -> l.resumo().acimaDoLimite())
    ), l -> l.resumo().acimaDoLimite() > 0 ? new Color[]{Cores.ATENCAO_FUNDO, Cores.ATENCAO_TEXTO} : null);

    private final JLabel lblTempoReal = new JLabel(" ");
    private final JLabel lblContadores = new JLabel();

    private final Timer timer = new Timer(TIQUE_MS, e -> atualizar());

    public JanelaPrincipal(Modelo modelo, ContadorErros erros, FilaDupla fila, Controlador controlador,
                           GerenciadorComandos comandos, GerenciadorParametros parametros, Metricas metricas,
                           Watchdog watchdog) {
        super("Supervisório - Módulo 3");
        this.modelo = modelo;
        this.erros = erros;
        this.fila = fila;
        this.controlador = controlador;
        this.parametros = parametros;
        this.comandos = comandos;
        this.metricas = metricas;
        this.watchdog = watchdog;
        this.painelChaves = new PainelChaves(comandos);
        // "Limpar encerrados": só some o que já terminou; o que está ativo fica (ISA-101/18.2).
        painelEventos.permitirLimpar(ev -> !ev.ativo(), EventoProtecao::idEvento);
        painelAlarmes.permitirLimpar(AlarmeCep::encerrado, AlarmeCep::idAlarme);
        painelCondicoes.permitirLimpar(c -> !c.ativo(System.currentTimeMillis()), c -> c); // 104/1 encerra após 2 s

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        add(criarBarraControle(), BorderLayout.NORTH);
        add(criarCentro(), BorderLayout.CENTER);
        add(criarRodape(), BorderLayout.SOUTH);
        setSize(1400, 900);
        setLocationRelativeTo(null);
    }

    private JPanel criarBarraControle() {
        JPanel topo = new JPanel(new BorderLayout());
        faixaWatchdog.setOpaque(true);
        faixaWatchdog.setBackground(Cores.ALARME_TEXTO);
        faixaWatchdog.setForeground(Color.WHITE);
        faixaWatchdog.setFont(faixaWatchdog.getFont().deriveFont(Font.BOLD, 15f));
        faixaWatchdog.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        faixaWatchdog.setVisible(false);
        topo.add(faixaWatchdog, BorderLayout.SOUTH);

        JPanel barra = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        topo.add(barra, BorderLayout.CENTER);
        barra.setBorder(BorderFactory.createTitledBorder("(1) Controle"));
        // Habilitados a cada tique conforme o estado do Controlador (etapa 11).
        btnIniciar.addActionListener(e -> controlador.iniciar());
        btnParar.addActionListener(e -> controlador.parar());
        lblEstado.setFont(lblEstado.getFont().deriveFont(Font.BOLD));
        barra.add(btnIniciar);
        barra.add(btnParar);
        barra.add(new JLabel("   Estado:"));
        barra.add(lblEstado);
        // IP do M1 e do M6 trocável sem reiniciar, com indicador do estado das conexões de saída.
        btnConexoes.addActionListener(e -> new DialogoConexoes(this, parametros, comandos).setVisible(true));
        for (JLabel l : new JLabel[]{lblConexaoMU, lblConexaoChaves}) {
            l.setOpaque(true);
            l.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        }
        barra.add(new JLabel("     "));
        barra.add(btnConexoes);
        barra.add(lblConexaoMU);
        barra.add(lblConexaoChaves);
        return topo;
    }

    private JPanel criarCentro() {
        JPanel seletor = new JPanel(new FlowLayout(FlowLayout.LEFT));
        seletor.add(new JLabel("MU:"));
        seletorMU.setPreferredSize(new Dimension(80, seletorMU.getPreferredSize().height));
        seletor.add(seletorMU);
        seletor.add(new JLabel("   Janela:"));
        seletorJanela.setSelectedIndex(1);
        seletor.add(seletorJanela);
        btnParametrizar.addActionListener(e -> {
            Integer mu = (Integer) seletorMU.getSelectedItem();
            if (mu != null) {
                new DialogoParametros(this, mu, parametros).setVisible(true);
            }
        });
        seletor.add(btnParametrizar);

        JPanel serie = new JPanel(new BorderLayout());
        serie.setBorder(BorderFactory.createTitledBorder("(2) Corrente do MU selecionado"));
        serie.add(seletor, BorderLayout.NORTH);
        serie.add(grafico, BorderLayout.CENTER);
        serie.add(lblSerie, BorderLayout.SOUTH);

        JTabbedPane abas = new JTabbedPane();
        abasEventos = abas;
        abas.addTab("Eventos de proteção", painelEventos);
        abas.addTab("Módulo 4: ocorrências", painelModulo4);
        abas.addTab("Módulo 4: avisos (104/1)", painelCondicoes);
        if (Boolean.getBoolean("sctr.teste.abaM4")) {
            abas.setSelectedComponent(painelModulo4); // para o print do teste T9 (make evidencias)
        }
        if (Boolean.getBoolean("sctr.teste.abaAvisos")) {
            abas.setSelectedComponent(painelCondicoes); // para o print dos avisos 104/1 apagando
        }
        JPanel area3 = new JPanel(new BorderLayout());
        area3.setBorder(BorderFactory.createTitledBorder("(3) Eventos"));
        area3.add(abas, BorderLayout.CENTER);

        // A área 3 ganha mais altura que as outras duas: tem o resumo, a tabela e as barras do Módulo 4.
        JPanel listas = new JPanel(new GridBagLayout());
        adicionarLinha(listas, area3, 0, 2.0);
        adicionarLinha(listas, painelChaves, 1, 1.0);
        adicionarLinha(listas, painelAlarmes, 2, 1.0);

        JPanel centro = new JPanel(new GridLayout(1, 2, 8, 0));
        centro.add(serie);
        centro.add(listas);
        return centro;
    }

    private static void adicionarLinha(JPanel destino, JPanel area, int linha, double peso) {
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.gridy = linha;
        g.weightx = 1;
        g.weighty = peso;
        g.fill = GridBagConstraints.BOTH;
        g.insets = new Insets(linha == 0 ? 0 : 4, 0, 0, 0);
        area.setPreferredSize(new Dimension(100, 100)); // altura dividida só pelos pesos
        destino.add(area, g);
    }

    private JPanel criarRodape() {
        JPanel rodape = new JPanel(new BorderLayout());
        JTabbedPane abas = new JTabbedPane();
        abas.addTab("Emissores", painelEmissores);
        abas.addTab("Tarefas (tempo real)", painelTarefas);
        abas.addTab("Latências", painelLatencias);
        abas.setPreferredSize(new Dimension(100, 210));
        rodape.add(abas, BorderLayout.CENTER);
        JPanel linhas = new JPanel(new GridLayout(2, 1));
        linhas.add(lblTempoReal);
        linhas.add(lblContadores);
        rodape.add(linhas, BorderLayout.SOUTH);
        return rodape;
    }

    // Começa a redesenhar a cada tique.
    public void iniciarAtualizacao() {
        timer.start();
    }

    // Chamado pelo Timer, na thread da interface (TR-03, Quadro 3.4.1.5). Tarefa τ3.
    private void atualizar() {
        long t0 = Tarefas.TIQUE.inicio();
        if (ultimoTiqueNs != 0) {
            Latencias.PERIODO_TIQUE.registrarNs(t0 - ultimoTiqueNs); // período real (jitter de liberação)
        }
        ultimoTiqueNs = t0;
        watchdog.batimentoTela();
        try {
            atualizarTela();
        } finally {
            Tarefas.TIQUE.fim(t0);
        }
    }

    // Contador de alarmes: ativos agora e total desde o início (por função, para os eventos).
    private void atualizarContadores(Retrato r) {
        Retrato.Contadores c = r.contadores();
        long eventosAtivos = r.eventos().stream().filter(EventoProtecao::ativo).count();
        String t = "Eventos de proteção (" + eventosAtivos + " ativos · " + c.eventos() + " no total: F50 "
                + c.f50() + ", F51 " + c.f51() + ")";
        if (!t.equals(tituloEventos)) {
            tituloEventos = t;
            abasEventos.setTitleAt(abasEventos.indexOfComponent(painelEventos), t);
        }
        long alarmesAbertos = r.alarmes().stream().filter(a -> !a.encerrado()).count();
        String ta = "(5) Alarmes do CEP: " + alarmesAbertos + " abertos · " + c.alarmes() + " no total";
        if (!ta.equals(tituloAlarmes)) {
            tituloAlarmes = ta;
            painelAlarmes.setBorder(BorderFactory.createTitledBorder(ta));
        }
    }

    private void atualizarTela() {
        Controlador.Estado estado = controlador.estado();
        boolean monitorando = estado == Controlador.Estado.MONITORANDO;
        lblEstado.setText(estado.texto);
        indicador(lblConexaoMU, "M1 (5100)", parametros.host(), parametros.quantosConectados(),
                parametros.quantosConhecidos(), monitorando);
        indicador(lblConexaoChaves, "M6 (5600)", comandos.host(), comandos.quantasConectadas(),
                comandos.chavesConhecidas().size(), monitorando);
        btnIniciar.setEnabled(estado == Controlador.Estado.PARADO);
        btnParar.setEnabled(monitorando);
        String aviso = controlador.pegarAviso();
        if (aviso != null) {
            JOptionPane.showMessageDialog(this, aviso, "Porta em uso", JOptionPane.ERROR_MESSAGE);
        }

        // Pede só a série do MU escolhido e só a janela de tempo que o gráfico mostra.
        Integer mu = (Integer) seletorMU.getSelectedItem();
        Retrato r = modelo.retrato(mu, JANELAS_MS[seletorJanela.getSelectedIndex()]);

        atualizarSeletor(r.mus());
        if (monitorando) {
            r.mus().forEach(parametros::conhecerMU); // heartbeat 1/1 na 5100 desde o início
        }
        // Eventos de proteção do MU mostrado viram marcas no gráfico, no instante da causa (ts).
        List<GraficoCorrente.Marca> marcas = new ArrayList<>();
        if (r.serie() != null) {
            for (EventoProtecao ev : r.eventos()) {
                if (ev.idMU() == r.serie().idMU()) {
                    marcas.add(new GraficoCorrente.Marca(ev.tsCausa(), "F" + ev.funcao()));
                }
            }
        }
        grafico.definir(r.serie(), marcas);
        lblSerie.setText(Formatos.resumoSerie(r.serie(), r.instante()));
        btnParametrizar.setEnabled(seletorMU.getSelectedItem() != null && monitorando);

        // Ativos/abertos primeiro; dentro de cada grupo, o mais recente primeiro.
        List<EventoProtecao> eventos = new ArrayList<>(r.eventos());
        eventos.sort(Comparator.comparing(EventoProtecao::ativo).reversed()
                .thenComparing(Comparator.comparingLong(EventoProtecao::tsCausa).reversed()));
        painelEventos.atualizar(eventos);
        atualizarContadores(r);

        List<CondicaoAtendida> condicoes = new ArrayList<>(r.condicoes());
        condicoes.sort(Comparator.comparingLong(CondicaoAtendida::ts).reversed());
        // O 104/1 apaga sozinho (2 s sem aviso novo): sem pacote novo a lista não muda, então a tabela
        // é repintada quando o número de avisos ativos muda, e o título da aba mostra esse número.
        long agoraMs = System.currentTimeMillis();
        long avisosAtivos = condicoes.stream().filter(c -> c.ativo(agoraMs)).count();
        if (!painelCondicoes.atualizar(condicoes) && avisosAtivos != avisosAtivosAntes) {
            painelCondicoes.tabela.repaint();
        }
        if (avisosAtivos != avisosAtivosAntes) {
            int aba = abasEventos.indexOfComponent(painelCondicoes);
            abasEventos.setTitleAt(aba, "Módulo 4: avisos (" + avisosAtivos + ")"); // curto: as 3 abas numa linha
            abasEventos.setToolTipTextAt(aba, avisosAtivos + " avisos 104/1 ativos (laranja até 2 s sem aviso novo)");
        }
        avisosAtivosAntes = avisosAtivos;
        Emissor m4 = r.emissores().stream().filter(e -> "4".equals(e.modulo())).findFirst().orElse(null);
        painelModulo4.atualizar(r.relatorioM4(), m4, r.instante());

        painelChaves.atualizar(r.chaves(), monitorando, r.instanteNs());

        List<AlarmeCep> alarmes = new ArrayList<>(r.alarmes());
        alarmes.sort(Comparator.comparing(AlarmeCep::encerrado)
                .thenComparing(Comparator.comparingLong(AlarmeCep::tsFim).reversed()));
        painelAlarmes.atualizar(alarmes);

        painelEmissores.atualizar(r.emissores());

        Metricas.Painel p = metricas.painel();
        painelTarefas.atualizar(p.tarefas());
        painelLatencias.atualizar(p.latencias());
        Histograma.Resumo tela = Latencias.TELA.acumulado();
        Histograma.Resumo fim = Latencias.FIM_A_FIM.acumulado();
        lblTempoReal.setText(String.format(Locale.ROOT,
                "  Até a tela: p99 %.1f ms (máx %.1f)   |   Fim a fim: p99 %.1f ms   |   U real %.2f de %d núcleos (Cp99 %.2f, Cmáx %.2f)   |   "
                        + "Pior pausa GC: %.0f ms   |   Reinícios do modelo: %d   |   Pior trava da tela: %d ms",
                tela.p99Ms(), tela.maxMs(), fim.p99Ms(), p.utilizacaoTotalReal(), Runtime.getRuntime().availableProcessors(),
                p.utilizacaoTotalP99(), p.utilizacaoTotal(), Latencias.PAUSA_GC.acumulado().maxMs(),
                watchdog.reinicios(), watchdog.piorTravaTelaMs()));
        lblContadores.setText(String.format(
                "  Fila eventos: %d/%d   |   Fila medidas: %d/%d   |   Medidas descartadas: %d   |   "
                        + "Eventos descartados: %d   |   104/1 resumidos: %d   |   Inválidos: %d   |   Tipos ignorados: %d",
                fila.tamanhoEventos(), fila.capacidadeEventos(), fila.tamanhoMedidas(), fila.capacidadeMedidas(),
                erros.medidasDescartadas(), erros.eventosDescartados(), erros.avisos104Resumidos(),
                erros.invalidos(), r.ignorados()));

        atualizarFaixaWatchdog();

        // RNF01: atraso do pacote mais antigo deste tique até aqui (local e fim a fim).
        if (r.recebidoNsMaisAntigo() > 0) {
            Latencias.TELA.registrarNs(System.nanoTime() - r.recebidoNsMaisAntigo());
            Latencias.FIM_A_FIM.registrarMs(System.currentTimeMillis() - r.tsMaisAntigo());
        }
    }

    // Faixa vermelha enquanto o watchdog diz que os dados estão congelados.
    // Verde: todas conectadas. Laranja: tentando (alguma sem conexão). Cinza: sem IP, parado ou
    // ainda nenhum MU/chave apareceu na 5300 (a conexão de saída só abre depois disso).
    private static void indicador(JLabel l, String nome, String host, int conectadas, int conhecidas,
                                  boolean monitorando) {
        String txt;
        Color fundo;
        Color texto;
        if (host.isEmpty()) {
            txt = nome + ": sem IP";
            fundo = Cores.INATIVO_FUNDO;
            texto = Cores.INATIVO_TEXTO;
        } else if (!monitorando || conhecidas == 0) {
            txt = nome + ": " + host + " · aguardando";
            fundo = Cores.INATIVO_FUNDO;
            texto = Cores.INATIVO_TEXTO;
        } else if (conectadas == conhecidas) {
            txt = nome + ": " + host + " · " + conectadas + "/" + conhecidas + " conectado";
            fundo = Cores.OK_FUNDO;
            texto = Cores.OK_TEXTO;
        } else {
            txt = nome + ": " + host + " · " + conectadas + "/" + conhecidas + " (tentando)";
            fundo = Cores.PRIORIDADE2_FUNDO;
            texto = Cores.PRIORIDADE2_TEXTO;
        }
        if (!txt.equals(l.getText())) {
            l.setText(txt);
            l.setBackground(fundo);
            l.setForeground(texto);
        }
    }

    private void atualizarFaixaWatchdog() {
        Watchdog.Situacao sit = watchdog.situacao();
        boolean mostrar = sit != Watchdog.Situacao.OK;
        if (mostrar) {
            faixaWatchdog.setText("DADOS CONGELADOS desde " + Formatos.hora(watchdog.desdeMs()) + ": "
                    + watchdog.motivo() + ". Os valores na tela podem estar desatualizados.");
        }
        if (faixaWatchdog.isVisible() != mostrar) {
            faixaWatchdog.setVisible(mostrar);
            revalidate();
        }
    }

    // Mantém a lista de MUs do seletor igual à do retrato, sem perder o MU escolhido.
    private void atualizarSeletor(List<Integer> mus) {
        List<Integer> atuais = new ArrayList<>();
        for (int i = 0; i < seletorMU.getItemCount(); i++) {
            atuais.add(seletorMU.getItemAt(i));
        }
        if (atuais.equals(new ArrayList<>(mus))) {
            return;
        }
        Object escolhido = seletorMU.getSelectedItem();
        seletorMU.removeAllItems();
        for (Integer mu : mus) {
            seletorMU.addItem(mu);
        }
        if (escolhido != null && mus.contains(escolhido)) {
            seletorMU.setSelectedItem(escolhido);
        }
    }
}
