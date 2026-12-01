package br.ufu.sctr.tela;

import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.List;
import java.util.Locale;

// Barras horizontais simples: um rótulo, uma barra proporcional ao maior valor e o número.
// Usado para as ocorrências do Módulo 4 por dispositivo (104/2, enunciado do M3, item c).
// Se não couberem todas, mostra as maiores e uma linha "+N outros".
public class GraficoBarras extends JPanel {

    public record Barra(String rotulo, long valor) {
    }

    private static final Color FUNDO = new Color(0xfcfcfb);
    private static final Color BARRA = new Color(0x2a78d6);
    private static final Color TEXTO = new Color(0x1f1e1d);
    private static final Color TEXTO_FRACO = new Color(0x6b6a65);
    private static final int MARGEM = 8, ALTURA_MAX_LINHA = 22, ALTURA_MIN_LINHA = 14;

    private final String titulo;
    private List<Barra> barras = List.of();
    private String vazio = "Nenhuma ocorrência";

    public GraficoBarras(String titulo) {
        this.titulo = titulo;
        setBackground(FUNDO);
        setPreferredSize(new Dimension(260, 160));
    }

    // Chamado na EDT. Redesenha só se mudou.
    public void definir(List<Barra> novas, String textoVazio) {
        if (novas.equals(barras) && textoVazio.equals(vazio)) {
            return;
        }
        barras = List.copyOf(novas);
        vazio = textoVazio;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            FontMetrics fm = g.getFontMetrics();
            int w = getWidth(), h = getHeight();
            int y = MARGEM + fm.getAscent();
            g.setColor(TEXTO_FRACO);
            g.drawString(titulo, MARGEM, y);
            y += 6;

            if (barras.isEmpty()) {
                g.drawString(vazio, MARGEM, y + fm.getHeight());
                return;
            }

            int disponivel = h - y - MARGEM;
            int linha = Math.max(ALTURA_MIN_LINHA, Math.min(ALTURA_MAX_LINHA, disponivel / barras.size()));
            int cabem = Math.max(1, disponivel / linha);
            int mostrar = barras.size() <= cabem ? barras.size() : cabem - 1; // a última vira "+N outros"
            mostrar = Math.max(1, mostrar);

            int larguraRotulo = 0, larguraValor = 0;
            long maior = 1;
            for (int i = 0; i < mostrar; i++) {
                Barra b = barras.get(i);
                larguraRotulo = Math.max(larguraRotulo, fm.stringWidth(b.rotulo()));
                larguraValor = Math.max(larguraValor, fm.stringWidth(numero(b.valor())));
                maior = Math.max(maior, b.valor());
            }
            larguraRotulo = Math.min(larguraRotulo, w / 3);
            int x0 = MARGEM + larguraRotulo + 8;
            int larguraBarras = Math.max(10, w - x0 - larguraValor - 2 * MARGEM);

            for (int i = 0; i < mostrar; i++) {
                Barra b = barras.get(i);
                int base = y + i * linha;
                int meio = base + linha / 2;
                g.setColor(TEXTO);
                g.drawString(cortar(b.rotulo(), fm, larguraRotulo), MARGEM, meio + fm.getAscent() / 2 - 1);
                int comp = (int) Math.round(larguraBarras * (double) b.valor() / maior);
                g.setColor(BARRA);
                g.fillRect(x0, base + 3, Math.max(b.valor() > 0 ? 2 : 0, comp), linha - 6);
                g.setColor(TEXTO);
                g.drawString(numero(b.valor()), x0 + comp + 6, meio + fm.getAscent() / 2 - 1);
            }
            if (mostrar < barras.size()) {
                g.setColor(TEXTO_FRACO);
                g.drawString("+" + (barras.size() - mostrar) + " outros", MARGEM,
                        y + mostrar * linha + linha / 2 + fm.getAscent() / 2 - 1);
            }
        } finally {
            g.dispose();
        }
    }

    // Corta o texto com "…" para caber na largura (o rótulo nunca invade a barra).
    private static String cortar(String texto, FontMetrics fm, int largura) {
        if (fm.stringWidth(texto) <= largura) {
            return texto;
        }
        String t = texto;
        while (t.length() > 1 && fm.stringWidth(t + "…") > largura) {
            t = t.substring(0, t.length() - 1);
        }
        return t + "…";
    }

    static String numero(long v) {
        return String.format(Locale.forLanguageTag("pt-BR"), "%,d", v);
    }
}
