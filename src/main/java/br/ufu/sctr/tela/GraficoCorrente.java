package br.ufu.sctr.tela;

import br.ufu.sctr.modelo.Serie;
import br.ufu.sctr.tempo.Tarefas;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.util.List;

// Área 2: gráfico de ia, ib e ic do MU selecionado ao longo do tempo (RF02).
// Desenha direto no Swing, a partir da Serie que veio no retrato. Passar o mouse mostra os valores.
// Eventos de proteção (101/1) do MU aparecem como linhas verticais no instante da CAUSA (tsMedida),
// e não no instante em que o 101/1 chegou: o eixo do gráfico é o tempo dos emissores (ts).
// O paintComponent é a tarefa τ4 (tempo medido em Tarefas.DESENHO).
public class GraficoCorrente extends JPanel {

    // Uma marca vertical: instante (ts) e rótulo curto (ex.: "F50").
    public record Marca(long ts, String rotulo) {
    }

    private static final Color MARCA = new Color(0xa32d2d);
    private static final BasicStroke TRACEJADO = new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
            10f, new float[]{5f, 4f}, 0f);
    private List<Marca> marcas = List.of();
    private static final BasicStroke LINHA = new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final BasicStroke LINHA_DENSA = new BasicStroke(1f);

    private static final Color FUNDO = new Color(0xfcfcfb);
    private static final Color GRADE = new Color(0xe6e5e0);
    private static final Color TEXTO = new Color(0x1f1e1d);
    private static final Color TEXTO_FRACO = new Color(0x6b6a65);
    // Modo evento: uma faixa estreita na base do gráfico, em âmbar (ISA-101: o fundo fica neutro e
    // a cor marca só o trecho anormal, sem cobrir as curvas).
    private static final Color FAIXA_EVENTO = new Color(0xD99A00);
    private static final int ALTURA_FAIXA = 6;
    private static final Color[] CORES = {new Color(0x2a78d6), new Color(0xeb6834), new Color(0x1baf7a)};
    private static final String[] NOMES = {"ia", "ib", "ic"};

    // Margens em volta da área de desenho, em pixels.
    private static final int ESQ = 52, DIR = 16, TOPO = 30, BASE = 26;

    private Serie serie;
    private int mouseX = -1;

    // Calculados a cada pintura.
    private int largura, altura;
    private double topoY;

    public GraficoCorrente() {
        setBackground(FUNDO);
        setPreferredSize(new Dimension(500, 300));
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                mouseX = e.getX();
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                mouseX = -1;
                repaint();
            }
        };
        addMouseMotionListener(mouse);
        addMouseListener(mouse);
    }

    // Chamado pela tela a cada tique, na thread da interface.
    public void definir(Serie nova, List<Marca> novasMarcas) {
        serie = nova;
        marcas = novasMarcas;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        long t0 = Tarefas.DESENHO.inicio();
        try {
            pintar(g0);
        } finally {
            Tarefas.DESENHO.fim(t0);
        }
    }

    private void pintar(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        largura = getWidth() - ESQ - DIR;
        altura = getHeight() - TOPO - BASE;
        Serie s = serie;
        if (largura >= 60 && altura >= 40) {
            if (s == null || s.tamanho() == 0) {
                String msg = s == null ? "Nenhuma medida recebida ainda."
                        : "MU " + s.idMU() + " sem medidas nesta janela de tempo.";
                g.setColor(TEXTO_FRACO);
                g.drawString(msg, ESQ + (largura - g.getFontMetrics().stringWidth(msg)) / 2, TOPO + altura / 2);
            } else {
                topoY = escalaY(s);
                desenharEixos(g, s);
                g.setClip(ESQ, TOPO, largura + 1, altura + 1);
                boolean temEvento = desenharFaixasDeEvento(g, s);
                // Com mais medidas que pixels (modo evento, 1 kHz), a linha vira colunas verticais de
                // mín/máx: aí antialiasing e traço de 2 px com cantos redondos só custam CPU (era o
                // maior C do programa) e não mudam a imagem. Linha fina e sem antialiasing nesse caso.
                boolean denso = s.tamanho() > 2 * largura;
                if (denso) {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
                    g.setStroke(LINHA_DENSA);
                } else {
                    g.setStroke(LINHA);
                }
                double[][] valores = {s.ia(), s.ib(), s.ic()};
                for (int k = 0; k < 3; k++) {
                    g.setColor(CORES[k]);
                    g.draw(linha(s, valores[k]));
                }
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                desenharMarcas(g, s);
                g.setClip(null);
                desenharLegenda(g, s, valores, temEvento);
                desenharLeituraDoMouse(g, s, valores);
            }
        }
        g.dispose();
    }

    private double x(Serie s, long ts) {
        return ESQ + (ts - s.inicio()) / (double) (s.fim() - s.inicio()) * largura;
    }

    private double y(double valor) {
        return TOPO + altura - valor / topoY * altura;
    }

    // Topo do eixo Y: um número "redondo" logo acima do maior valor visível.
    private static double escalaY(Serie s) {
        double max = 0;
        for (int i = 0; i < s.tamanho(); i++) {
            max = Math.max(max, Math.max(s.ia()[i], Math.max(s.ib()[i], s.ic()[i])));
        }
        double passo = passoRedondo(max * 1.05 / 4);
        return Math.max(passo, Math.ceil(max * 1.05 / passo) * passo);
    }

    // Arredonda para 1, 2 ou 5 vezes uma potência de 10 (ex.: 37 -> 50).
    private static double passoRedondo(double bruto) {
        if (bruto <= 0) {
            return 1;
        }
        double potencia = Math.pow(10, Math.floor(Math.log10(bruto)));
        double fracao = bruto / potencia;
        return (fracao <= 1 ? 1 : fracao <= 2 ? 2 : fracao <= 5 ? 5 : 10) * potencia;
    }

    private void desenharEixos(Graphics2D g, Serie s) {
        FontMetrics fm = g.getFontMetrics();
        double passo = passoRedondo(topoY / 4);
        String formato = passo >= 1 ? "%.0f" : "%.2f";
        for (double v = 0; v <= topoY + passo / 1000; v += passo) {
            int yy = (int) Math.round(y(v));
            g.setColor(GRADE);
            g.drawLine(ESQ, yy, ESQ + largura, yy);
            String rotulo = String.format(formato, v);
            g.setColor(TEXTO_FRACO);
            g.drawString(rotulo, ESQ - 6 - fm.stringWidth(rotulo), yy + fm.getAscent() / 2 - 1);
        }
        for (int i = 0; i <= 4; i++) {
            long t = s.inicio() + (s.fim() - s.inicio()) * i / 4;
            int xx = ESQ + largura * i / 4;
            g.setColor(GRADE);
            g.drawLine(xx, TOPO, xx, TOPO + altura);
            String rotulo = Formatos.horaCurta(t);
            int lx = i == 0 ? xx : i == 4 ? xx - fm.stringWidth(rotulo) : xx - fm.stringWidth(rotulo) / 2;
            g.setColor(TEXTO_FRACO);
            g.drawString(rotulo, lx, TOPO + altura + fm.getAscent() + 6);
        }
        g.drawString("Corrente (A)", 6, 18);
    }

    private void desenharMarcas(Graphics2D g, Serie s) {
        g.setStroke(TRACEJADO);
        g.setColor(MARCA);
        for (Marca m : marcas) {
            if (m.ts() < s.inicio() || m.ts() > s.fim()) {
                continue;
            }
            int xx = (int) Math.round(x(s, m.ts()));
            g.drawLine(xx, TOPO, xx, TOPO + altura);
            g.drawString(m.rotulo(), xx + 3, TOPO + 12);
        }
        g.setStroke(new BasicStroke(1f));
    }

    // Faixa âmbar na base onde as medidas vieram de 99/2 (MU em modo evento).
    private boolean desenharFaixasDeEvento(Graphics2D g, Serie s) {
        boolean achou = false;
        g.setColor(FAIXA_EVENTO);
        int i = 0;
        while (i < s.tamanho()) {
            if (!s.evento()[i]) {
                i++;
                continue;
            }
            int fim = i;
            while (fim + 1 < s.tamanho() && s.evento()[fim + 1]) {
                fim++;
            }
            int x1 = (int) x(s, s.ts()[i]);
            int x2 = (int) Math.ceil(x(s, s.ts()[fim]));
            g.fillRect(x1 - 1, TOPO + altura - ALTURA_FAIXA, Math.max(3, x2 - x1 + 2), ALTURA_FAIXA);
            achou = true;
            i = fim + 1;
        }
        return achou;
    }

    // Monta a linha de uma fase. Com mais pontos que pixels, desenha só o mínimo e o máximo
    // de cada coluna: o desenho fica igual e o custo não cresce com a rajada de 99/2.
    private Path2D linha(Serie s, double[] v) {
        Path2D.Double caminho = new Path2D.Double();
        int n = s.tamanho();
        if (n <= 2 * largura) {
            for (int i = 0; i < n; i++) {
                ponto(caminho, x(s, s.ts()[i]), y(v[i]));
            }
            return caminho;
        }
        int coluna = Integer.MIN_VALUE;
        double min = 0, max = 0;
        for (int i = 0; i < n; i++) {
            int c = (int) Math.floor(x(s, s.ts()[i]));
            if (c != coluna) {
                if (coluna != Integer.MIN_VALUE) {
                    ponto(caminho, coluna, y(min));
                    ponto(caminho, coluna, y(max));
                }
                coluna = c;
                min = max = v[i];
            } else {
                min = Math.min(min, v[i]);
                max = Math.max(max, v[i]);
            }
        }
        ponto(caminho, coluna, y(min));
        ponto(caminho, coluna, y(max));
        return caminho;
    }

    private static void ponto(Path2D caminho, double px, double py) {
        if (caminho.getCurrentPoint() == null) {
            caminho.moveTo(px, py);
        } else {
            caminho.lineTo(px, py);
        }
    }

    // Legenda no alto, à direita: cor, nome da fase e o valor mais recente.
    private void desenharLegenda(Graphics2D g, Serie s, double[][] valores, boolean temEvento) {
        FontMetrics fm = g.getFontMetrics();
        int ultimo = s.tamanho() - 1;
        int px = ESQ + largura;
        for (int k = 2; k >= 0; k--) {
            String texto = String.format("%s %.1f A", NOMES[k], valores[k][ultimo]);
            px -= fm.stringWidth(texto);
            g.setColor(TEXTO);
            g.drawString(texto, px, 18);
            px -= 20;
            g.setColor(CORES[k]);
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawLine(px, 14, px + 14, 14);
            px -= 16;
        }
        if (temEvento) {
            String texto = "modo evento (99/2)";
            px -= fm.stringWidth(texto);
            g.setColor(TEXTO);
            g.drawString(texto, px, 18);
            px -= 18;
            g.setColor(FAIXA_EVENTO);
            g.fillRect(px, 11, 12, ALTURA_FAIXA);
        }
    }

    // Linha vertical e caixa com os valores da medida mais próxima do mouse.
    private void desenharLeituraDoMouse(Graphics2D g, Serie s, double[][] valores) {
        if (mouseX < ESQ || mouseX > ESQ + largura) {
            return;
        }
        long alvo = s.inicio() + Math.round((mouseX - ESQ) / (double) largura * (s.fim() - s.inicio()));
        int i = maisProxima(s.ts(), alvo);
        int px = (int) Math.round(x(s, s.ts()[i]));
        if (px < ESQ || px > ESQ + largura) {
            return;
        }
        g.setStroke(new BasicStroke(1f));
        g.setColor(TEXTO_FRACO);
        g.drawLine(px, TOPO, px, TOPO + altura);
        for (int k = 0; k < 3; k++) {
            int py = (int) Math.round(y(valores[k][i]));
            g.setColor(FUNDO);
            g.fillOval(px - 6, py - 6, 12, 12);
            g.setColor(CORES[k]);
            g.fillOval(px - 4, py - 4, 8, 8);
        }

        FontMetrics fm = g.getFontMetrics();
        String[] linhas = new String[4];
        linhas[0] = Formatos.hora(s.ts()[i]) + (s.evento()[i] ? "  EVENTO" : "");
        int larguraCaixa = fm.stringWidth(linhas[0]);
        for (int k = 0; k < 3; k++) {
            linhas[k + 1] = String.format("%s  %.1f A", NOMES[k], valores[k][i]);
            larguraCaixa = Math.max(larguraCaixa, 16 + fm.stringWidth(linhas[k + 1]));
        }
        larguraCaixa += 16;
        int alturaLinha = fm.getHeight() + 2;
        int alturaCaixa = 4 * alturaLinha + 10;
        int cx = px + 12 + larguraCaixa > ESQ + largura ? px - 12 - larguraCaixa : px + 12;
        int cy = TOPO + 8;
        g.setColor(new Color(255, 255, 255, 235));
        g.fillRoundRect(cx, cy, larguraCaixa, alturaCaixa, 8, 8);
        g.setColor(GRADE);
        g.drawRoundRect(cx, cy, larguraCaixa, alturaCaixa, 8, 8);
        g.setColor(TEXTO_FRACO);
        g.drawString(linhas[0], cx + 8, cy + 4 + fm.getAscent());
        for (int k = 0; k < 3; k++) {
            int base = cy + 4 + (k + 1) * alturaLinha + fm.getAscent();
            g.setColor(CORES[k]);
            g.fillOval(cx + 8, base - 9, 9, 9);
            g.setColor(TEXTO);
            g.drawString(linhas[k + 1], cx + 24, base);
        }
    }

    // Busca binária: índice da medida com ts mais perto do alvo.
    private static int maisProxima(long[] ts, long alvo) {
        int a = 0, b = ts.length - 1;
        while (a < b) {
            int meio = (a + b) / 2;
            if (ts[meio] < alvo) {
                a = meio + 1;
            } else {
                b = meio;
            }
        }
        return a > 0 && alvo - ts[a - 1] < ts[a] - alvo ? a - 1 : a;
    }
}
