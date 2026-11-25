package br.ufu.sctr.tela;

import br.ufu.sctr.controle.Controlador;
import br.ufu.sctr.controle.Metricas;
import br.ufu.sctr.modelo.AlarmeCep;
import br.ufu.sctr.modelo.CondicaoAtendida;
import br.ufu.sctr.modelo.Emissor;
import br.ufu.sctr.modelo.EventoProtecao;
import br.ufu.sctr.modelo.Modelo;
import br.ufu.sctr.modelo.Retrato;
import br.ufu.sctr.rede.ContadorErros;
import br.ufu.sctr.rede.GerenciadorComandos;
import br.ufu.sctr.rede.GerenciadorParametros;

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
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.BlockingQueue;

// Tela única do supervisório, com as 5 áreas da Tabela 2.4.2.1 do TR-03.
// Tudo aqui roda na thread da interface (EDT). A tela só lê o retrato; nunca a rede.
public class JanelaPrincipal extends JFrame {

    // Período do redesenho: 50 ms = 20 quadros/s, folga grande para os 200 ms do RNF01.
    private static final int TIQUE_MS = 50;

    private final Modelo modelo;
    private final ContadorErros erros;
    private final BlockingQueue<?> fila;
    private final int capacidadeFila;
    private final Controlador controlador;
    private final GerenciadorParametros parametros;
    private final Metricas metricas;

    // (1) Barra de controle
    private final JButton btnIniciar = new JButton("Iniciar");
    private final JButton btnParar = new JButton("Parar");
    private final JLabel lblEstado = new JLabel();

    // (2) Gráfico de corrente do MU selecionado (etapa 8)
    private static final String[] JANELAS = {"10 s", "30 s", "1 min", "5 min", "10 min"};
    private static final long[] JANELAS_MS = {10_000, 30_000, 60_000, 300_000, 600_000};
    private final JComboBox<Integer> seletorMU = new JComboBox<>();
    private final JComboBox<String> seletorJanela = new JComboBox<>(JANELAS);
    private final JButton btnParametrizar = new JButton("Parametrizar MU");
    private final GraficoCorrente grafico = new GraficoCorrente();
    private final JLabel lblSerie = new JLabel(" ");

    // (3) Eventos de proteção e condições do Módulo 4
    private final PainelTabela<EventoProtecao> painelEventos = new PainelTabela<>(null, List.of(
            new TabelaLinhas.Coluna<>("Situação", ev -> ev.ativo() ? "ATIVO" : "encerrado"),
            new TabelaLinhas.Coluna<>("Início", ev -> Formatos.hora(ev.tsInicio())),
            new TabelaLinhas.Coluna<>("MU", EventoProtecao::idMU),
            new TabelaLinhas.Coluna<>("Ativo", EventoProtecao::idAtivo),
            new TabelaLinhas.Coluna<>("Função", EventoProtecao::funcao),
            new TabelaLinhas.Coluna<>("Fases", ev -> String.join(",", ev.fases())),
            new TabelaLinhas.Coluna<>("Id", EventoProtecao::idEvento)
    ), ev -> ev.ativo() ? new Color[]{Cores.ATENCAO_FUNDO, Cores.ATENCAO_TEXTO}
            : new Color[]{Cores.INATIVO_FUNDO, Cores.INATIVO_TEXTO});

    private final PainelTabela<CondicaoAtendida> painelCondicoes = new PainelTabela<>(null, List.of(
            new TabelaLinhas.Coluna<>("Hora", c -> Formatos.hora(c.ts())),
            new TabelaLinhas.Coluna<>("Condição", CondicaoAtendida::idCondicao),
            new TabelaLinhas.Coluna<>("Descrição", CondicaoAtendida::descricao),
            new TabelaLinhas.Coluna<>("Disparo", c -> c.tipoDisparo() + " de " + c.moduloDisparo() + ":"
                    + c.idOrigemDisparo() + " seq " + c.seqDisparo())
    ), c -> null);

    // (4) Chaves, com o comando manual
    private final PainelChaves painelChaves;

    // (5) Alarmes do CEP
    private final PainelTabela<AlarmeCep> painelAlarmes = new PainelTabela<>("(5) Alarmes do CEP", List.of(
            new TabelaLinhas.Coluna<>("Situação", a -> a.encerrado() ? "encerrado" : "ABERTO"),
            new TabelaLinhas.Coluna<>("Quadra", AlarmeCep::quadra),
            new TabelaLinhas.Coluna<>("Código", AlarmeCep::codigoEvento),
            new TabelaLinhas.Coluna<>("Eventos", AlarmeCep::quantidadeEventos),
            new TabelaLinhas.Coluna<>("Casas", a -> a.casasAfetadas().size()),
            new TabelaLinhas.Coluna<>("Desde", a -> Formatos.hora(a.tsInicio())),
            new TabelaLinhas.Coluna<>("Id", AlarmeCep::idAlarme)
    ), a -> a.encerrado() ? new Color[]{Cores.INATIVO_FUNDO, Cores.INATIVO_TEXTO}
            : new Color[]{Cores.ALARME_FUNDO, Cores.ALARME_TEXTO});

    // Rodapé: emissores e contadores
    private final PainelTabela<Emissor> painelEmissores = new PainelTabela<>("Emissores", List.of(
            new TabelaLinhas.Coluna<>("Módulo", Emissor::modulo),
            new TabelaLinhas.Coluna<>("Id", Emissor::idOrigem),
            new TabelaLinhas.Coluna<>("Situação", e -> e.conectado() ? "conectado"
                    : "DESCONECTADO desde " + Formatos.hora(e.ultimoRecebimento())),
            new TabelaLinhas.Coluna<>("Último seq", Emissor::ultimoSeq),
            new TabelaLinhas.Coluna<>("Perdidos", Emissor::perdidos),
            new TabelaLinhas.Coluna<>("Duplicados", Emissor::duplicados)
    ), e -> e.conectado() ? null : new Color[]{Cores.INATIVO_FUNDO, Cores.INATIVO_TEXTO});
    private final JLabel lblContadores = new JLabel();

    private final Timer timer = new Timer(TIQUE_MS, e -> atualizar());

    public JanelaPrincipal(Modelo modelo, ContadorErros erros, BlockingQueue<?> fila, Controlador controlador,
                           GerenciadorComandos comandos, GerenciadorParametros parametros, Metricas metricas) {
        super("Supervisório - Módulo 3");
        this.modelo = modelo;
        this.erros = erros;
        this.fila = fila;
        this.capacidadeFila = fila.size() + fila.remainingCapacity();
        this.controlador = controlador;
        this.parametros = parametros;
        this.metricas = metricas;
        this.painelChaves = new PainelChaves(comandos);

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        add(criarBarraControle(), BorderLayout.NORTH);
        add(criarCentro(), BorderLayout.CENTER);
        add(criarRodape(), BorderLayout.SOUTH);
        setSize(1300, 850);
        setLocationRelativeTo(null);
    }

    private JPanel criarBarraControle() {
        JPanel barra = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        barra.setBorder(BorderFactory.createTitledBorder("(1) Controle"));
        // Habilitados a cada tique conforme o estado do Controlador (etapa 11).
        btnIniciar.addActionListener(e -> controlador.iniciar());
        btnParar.addActionListener(e -> controlador.parar());
        lblEstado.setFont(lblEstado.getFont().deriveFont(Font.BOLD));
        barra.add(btnIniciar);
        barra.add(btnParar);
        barra.add(new JLabel("   Estado:"));
        barra.add(lblEstado);
        return barra;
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
        abas.addTab("Eventos de proteção", painelEventos);
        abas.addTab("Condições do Módulo 4", painelCondicoes);
        JPanel area3 = new JPanel(new BorderLayout());
        area3.setBorder(BorderFactory.createTitledBorder("(3) Eventos"));
        area3.add(abas, BorderLayout.CENTER);

        JPanel listas = new JPanel(new GridLayout(3, 1, 0, 8));
        listas.add(area3);
        listas.add(painelChaves);
        listas.add(painelAlarmes);

        JPanel centro = new JPanel(new GridLayout(1, 2, 8, 0));
        centro.add(serie);
        centro.add(listas);
        return centro;
    }

    private JPanel criarRodape() {
        JPanel rodape = new JPanel(new BorderLayout());
        painelEmissores.setPreferredSize(new Dimension(100, 150));
        rodape.add(painelEmissores, BorderLayout.CENTER);
        rodape.add(lblContadores, BorderLayout.SOUTH);
        return rodape;
    }

    // Começa a redesenhar a cada tique.
    public void iniciarAtualizacao() {
        timer.start();
    }

    // Chamado pelo Timer, na thread da interface (TR-03, Quadro 3.4.1.5).
    private void atualizar() {
        Controlador.Estado estado = controlador.estado();
        boolean monitorando = estado == Controlador.Estado.MONITORANDO;
        lblEstado.setText(estado.texto);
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
        grafico.definir(r.serie());
        lblSerie.setText(Formatos.resumoSerie(r.serie()));
        btnParametrizar.setEnabled(seletorMU.getSelectedItem() != null && monitorando);

        // Ativos/abertos primeiro; dentro de cada grupo, o mais recente primeiro.
        List<EventoProtecao> eventos = new ArrayList<>(r.eventos());
        eventos.sort(Comparator.comparing(EventoProtecao::ativo).reversed()
                .thenComparing(Comparator.comparingLong(EventoProtecao::tsInicio).reversed()));
        painelEventos.atualizar(eventos);

        List<CondicaoAtendida> condicoes = new ArrayList<>(r.condicoes());
        condicoes.sort(Comparator.comparingLong(CondicaoAtendida::ts).reversed());
        painelCondicoes.atualizar(condicoes);

        painelChaves.atualizar(r.chaves(), monitorando);

        List<AlarmeCep> alarmes = new ArrayList<>(r.alarmes());
        alarmes.sort(Comparator.comparing(AlarmeCep::encerrado)
                .thenComparing(Comparator.comparingLong(AlarmeCep::tsFim).reversed()));
        painelAlarmes.atualizar(alarmes);

        painelEmissores.atualizar(r.emissores());

        lblContadores.setText(String.format(
                "  Inválidos: %d   |   Descartados por fila cheia: %d   |   Fila: %d/%d   |   Tipos ignorados: %d",
                erros.invalidos(), erros.descartadosFilaCheia(), fila.size(), capacidadeFila, r.ignorados()));

        // RNF01: atraso do pacote mais antigo deste tique até aqui.
        if (r.recebidoMaisAntigo() > 0) {
            metricas.atraso(System.currentTimeMillis() - r.recebidoMaisAntigo());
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
