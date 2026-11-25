package br.ufu.sctr.tela;

import br.ufu.sctr.modelo.Modelo;
import br.ufu.sctr.modelo.Retrato;
import br.ufu.sctr.rede.ContadorErros;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Timer;
import javax.swing.text.DefaultCaret;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;

// Tela única do supervisório, com as 5 áreas da Tabela 2.4.2.1 do TR-03.
// Tudo aqui roda na thread da interface (EDT). A tela só lê o retrat; nunca a rede.

public class JanelaPrincipal extends JFrame {

    // Período do redesenho: 50ms = 20 quadrados/s, folga grande para os 200 ms do RNF01.
    private static final int TIQUE_MS = 50;

    private final Modelo modelo;
    private final ContadorErros erros;
    private final BlockingQueue<?> fila;
    private final int capacidadeFila;

    // (1) Barra de controle
    private final JButton btnIniciar = new JButton("Iniciar");
    private final JButton btnParar = new JButton("Parar");
    private final JLabel lblEstado = new JLabel();

    // (2) Gráfico de corrente do MU selecionado
    private static final String[] JANELAS = {"10 s", "30 s", "1 min", "5 min", "10 min"};
    private static final long[] JANELAS_MS = {10_000, 30_000, 60_000, 300_000, 600_000};
    private final JComboBox<Integer> seletorMU = new JComboBox<>();
    private final JComboBox<String> seletorJanela = new JComboBox<>(JANELAS);
    private final GraficoCorrente grafico = new GraficoCorrente();
    private final JLabel lblSerie = new JLabel(" ");

    // (3) (4) (5) Lista (texto  até etapa 9)
    private final JTextArea txtEventos = criarArea();
    private final JTextArea txtChaves = criarArea();
    private final JTextArea txtAlarmes = criarArea();
    private final JTextArea txtEmissores = criarArea();
    private final JLabel lblContadores = new JLabel();

    private final Timer timer =  new Timer(TIQUE_MS, e -> atualizar());

    public JanelaPrincipal(Modelo modelo, ContadorErros erros, BlockingQueue<?> fila) {
        super("Supervisório - Módulo 3");
        this.modelo = modelo;
        this.erros = erros;
        this.fila = fila;
        this.capacidadeFila = fila.size() + fila.remainingCapacity();


        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        add(criarBarraControle(), BorderLayout.NORTH);
        add(criarCentro(), BorderLayout.CENTER);
        add(criarRodape(), BorderLayout.SOUTH);
        setSize(1200, 800);
        setLocationRelativeTo(null);
    }

        private JPanel criarBarraControle() {
            JPanel barra = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
            barra.setBorder(BorderFactory.createTitledBorder("(1) Controle"));

            // Iniciar e Parar passam a funcionar na etapa 10.
            btnIniciar.setEnabled(false);
            btnParar.setEnabled(false);
            btnIniciar.setToolTipText("Disponível na etapa 10");
            btnParar.setToolTipText("Disponível na etapa 10");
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

        JPanel serie = new JPanel(new BorderLayout());
        serie.setBorder(BorderFactory.createTitledBorder("(2) Corrente do MU selecionado"));
        serie.add(seletor, BorderLayout.NORTH);
        serie.add(grafico, BorderLayout.CENTER);
        serie.add(lblSerie, BorderLayout.SOUTH);

        JPanel listas = new JPanel(new GridLayout(3, 1, 0, 8));
        listas.add(comTitulo("(3) Eventos de proteção", txtEventos));
        listas.add(comTitulo("(4) Chaves", txtChaves));
        listas.add(comTitulo("(5) Alarmes do CEP", txtAlarmes));

        JPanel centro = new JPanel(new GridLayout(1, 2, 8, 0));
        centro.add(serie);
        centro.add(listas);
        return centro;
    }

    private JPanel criarRodape() {
        JPanel rodape = new JPanel(new BorderLayout());
        rodape.setBorder(BorderFactory.createTitledBorder("(5) Emissores"));
        txtEmissores.setRows(5);
        rodape.add(new JScrollPane(txtEmissores), BorderLayout.CENTER);
        rodape.add(lblContadores, BorderLayout.SOUTH);
        return rodape;
    }

    public void setEstado(String estado) {
        lblEstado.setText(estado);
    }

    // Começa a redesenhar a cada tique.
    public void iniciarAtualizacao() {
        timer.start();
    }

    // Chamado pelo Timer, na thread da interface (TR-03, Quadro 3.4.1.5).
    private void atualizar() {
        // Pede só a série do MU escolhido e só a janela de tempo que o gráfico mostra.
        Integer mu = (Integer) seletorMU.getSelectedItem();
        Retrato r = modelo.retrato(mu, JANELAS_MS[seletorJanela.getSelectedIndex()]);

        atualizarSeletor(r.mus());
        grafico.definir(r.serie());
        lblSerie.setText(Formatos.resumoSerie(r.serie()));

        definir(txtEventos, Formatos.eventos(r.eventos()));
        definir(txtChaves, Formatos.chaves(r.chaves()));
        definir(txtAlarmes, Formatos.alarmes(r.alarmes()));
        definir(txtEmissores, Formatos.emissores(r.emissores()));

        lblContadores.setText(String.format(
                "  Inválidos: %d   |   Descartados por fila cheia: %d   |   Fila: %d/%d   |   Tipos ignorados: %d",
                erros.invalidos(), erros.descartadosFilaCheia(), fila.size(), capacidadeFila, r.ignorados()));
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

    // Só troca o texto se mudou: evita piscar e não mexe na rolagem à toa.
    private static void definir(JTextArea area, String texto) {
        if (!texto.equals(area.getText())) {
            area.setText(texto);
        }
    }

    private static JTextArea criarArea() {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        // Não rolar para o fim a cada setText.
        ((DefaultCaret) area.getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
        return area;
    }

    private static Component comTitulo(String titulo, JTextArea area) {
        JPanel painel = new JPanel(new BorderLayout());
        painel.setBorder(BorderFactory.createTitledBorder(titulo));
        painel.add(new JScrollPane(area), BorderLayout.CENTER);
        return painel;
    }

}