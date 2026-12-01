package br.ufu.sctr.tela;

import br.ufu.sctr.modelo.CondicaoM4;
import br.ufu.sctr.modelo.ContagemIed;
import br.ufu.sctr.modelo.Emissor;
import br.ufu.sctr.modelo.RelatorioM4;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import java.awt.BorderLayout;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

// Área 3, aba do Módulo 4 (filtros): o relatório periódico 104/2 (contrato v1.2), que atende ao
// item c do enunciado do M3: "eventos gerados pelo módulo 4, seja por evento (acumulado), seja
// por dispositivo".
//  - topo: totais do último relatório, taxa, idade do dado e situação;
//  - esquerda: tabela por condição (acumulado), com estado e dispositivos;
//  - direita: barras por dispositivo (acumulado, todas as condições).
// Os contadores são acumulados no M4: a tela mostra o último 104/2, sem somar nada.
public class PainelModulo4 extends JPanel {

    private final JLabel resumo = new JLabel(" ");
    private final GraficoBarras barras = new GraficoBarras("Ocorrências por dispositivo (acumulado)");
    private long totalAtual = 0;

    private final PainelTabela<CondicaoM4> tabela = new PainelTabela<>(null, List.of(
            new TabelaLinhas.Coluna<>("Id", CondicaoM4::idCondicao),
            new TabelaLinhas.Coluna<>("Condição", CondicaoM4::descricao),
            new TabelaLinhas.Coluna<>("Estado", CondicaoM4::estado),
            new TabelaLinhas.Coluna<>("Ocorrências", c -> GraficoBarras.numero(c.ocorrencias())),
            new TabelaLinhas.Coluna<>("% do total", c -> totalAtual == 0 ? "-"
                    : String.format(Locale.forLanguageTag("pt-BR"), "%.1f", 100.0 * c.ocorrencias() / totalAtual)),
            new TabelaLinhas.Coluna<>("Por dispositivo", CondicaoM4::resumoDispositivos)
    ), c -> c.emFalha() ? new Color[]{Cores.ALARME_FUNDO, Cores.ALARME_TEXTO}
            : c.pausada() ? new Color[]{Cores.INATIVO_FUNDO, Cores.INATIVO_TEXTO} : null);

    public PainelModulo4() {
        super(new BorderLayout(0, 4));
        resumo.setOpaque(true);
        resumo.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
        add(resumo, BorderLayout.NORTH);
        JSplitPane divisao = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, tabela, barras);
        divisao.setResizeWeight(0.6);
        divisao.setBorder(null);
        add(divisao, BorderLayout.CENTER);
    }

    // Chamado a cada tique, na EDT. emissorM4 = linha do Módulo 4 na tabela de emissores (ou null).
    public void atualizar(RelatorioM4 r, Emissor emissorM4, long agora) {
        if (r == null) {
            totalAtual = 0;
            definirResumo("Aguardando o primeiro relatório (104/2) do Módulo 4.", null);
            tabela.atualizar(List.of());
            barras.definir(List.of(), "Sem relatório do Módulo 4");
            return;
        }
        totalAtual = r.totalOcorrencias();

        List<CondicaoM4> conds = new ArrayList<>(r.condicoes());
        conds.sort(Comparator.comparingInt(CondicaoM4::idCondicao));
        tabela.atualizar(conds);

        List<GraficoBarras.Barra> lista = new ArrayList<>();
        r.porIED().stream()
                .sorted(Comparator.comparingLong(ContagemIed::ocorrencias).reversed()
                        .thenComparing(ContagemIed::chaveIED))
                .forEach(c -> lista.add(new GraficoBarras.Barra(c.rotulo(), c.ocorrencias())));
        barras.definir(lista, "Nenhuma ocorrência ainda");

        long idade = Math.max(0, agora - r.recebidoEm());
        boolean desconectado = emissorM4 != null && !emissorM4.conectado();
        boolean atrasado = idade > r.limiteAtrasoMs();
        long falhas = r.condicoes().stream().filter(CondicaoM4::emFalha).count();
        long pausadas = r.condicoes().stream().filter(CondicaoM4::pausada).count();

        String situacao;
        Color[] cores = null;
        if (desconectado || atrasado) {
            situacao = "<b>SEM RELATÓRIO há " + Formatos.idade(idade) + "</b>"
                    + (desconectado ? " (Módulo 4 desconectado)" : "") + ": valores congelados";
            cores = new Color[]{Cores.ATENCAO_FUNDO, Cores.ATENCAO_TEXTO};
        } else {
            situacao = "Último 104/2 há " + Formatos.idade(idade);
        }
        if (falhas > 0) {
            cores = new Color[]{Cores.ALARME_FUNDO, Cores.ALARME_TEXTO};
        }

        Locale br = Locale.forLanguageTag("pt-BR");
        String taxa = Double.isNaN(r.ocorrenciasPorSegundo()) ? "-"
                : String.format(br, "%.1f", r.ocorrenciasPorSegundo());
        String intervalo = r.intervaloUltimoMs() < 0 ? ""
                : " (intervalo " + r.intervaloUltimoMs() + " ms, máx " + r.intervaloMaxMs() + ")";
        String linha1 = "<b>" + GraficoBarras.numero(r.totalOcorrencias()) + " ocorrências</b> (" + taxa + "/s)"
                + " &nbsp;|&nbsp; " + r.condicoes().size() + " condições"
                + (pausadas > 0 ? ", " + pausadas + " pausada(s)" : "")
                + (falhas > 0 ? ", <b>" + falhas + " EM FALHA</b>" : "")
                + " &nbsp;|&nbsp; " + GraficoBarras.numero(r.pacotesRecebidos()) + " pacotes analisados"
                + (r.somaConfere() ? "" : " &nbsp;|&nbsp; <b>soma por dispositivo ≠ total</b>");
        String linha2 = situacao + intervalo
                + " &nbsp;|&nbsp; emissores no M4: " + r.emissoresAtivos() + " ativos, " + r.emissoresPerdidos() + " perdidos"
                + (r.reinicios() > 0 ? " &nbsp;|&nbsp; M4 reiniciou " + r.reinicios() + "x" : "");
        definirResumo("<html>" + linha1 + "<br>" + linha2 + "</html>", cores);
    }

    private void definirResumo(String texto, Color[] cores) {
        if (!texto.equals(resumo.getText())) {
            resumo.setText(texto);
        }
        resumo.setBackground(cores != null ? cores[0] : getBackground());
        resumo.setForeground(cores != null ? cores[1] : getForeground());
    }
}
