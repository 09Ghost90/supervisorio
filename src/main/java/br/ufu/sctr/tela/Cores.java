package br.ufu.sctr.tela;

import java.awt.Color;

// Paleta no espírito da ISA-101: fundo neutro no normal, cor só para o que pede atenção.
public final class Cores {

    // Prioridade 1 (vermelho): proteção atuou (101/1 ativo, F50 ou F51), falha, chave INDEFINIDA.
    public static final Color ALARME_FUNDO = new Color(0xF8D7DA);
    public static final Color ALARME_TEXTO = new Color(0x842029);
    // Prioridade 2 (laranja): condição anormal que ainda não é trip (aviso 104/1 do Módulo 4).
    public static final Color PRIORIDADE2_FUNDO = new Color(0xFFE0B2);
    public static final Color PRIORIDADE2_TEXTO = new Color(0x8A3B00);
    public static final Color ATENCAO_FUNDO = new Color(0xFFF3CD);   // evento ativo, comando pendente
    public static final Color ATENCAO_TEXTO = new Color(0x664D03);
    public static final Color MANUTENCAO_FUNDO = new Color(0xDCE6F5);
    public static final Color MANUTENCAO_TEXTO = new Color(0x1F3B70);
    public static final Color OK_FUNDO = new Color(0xD1E7DD);         // conexão de saída aberta
    public static final Color OK_TEXTO = new Color(0x0F5132);
    public static final Color INATIVO_FUNDO = new Color(0xEEEEEE);   // emissor desconectado, item encerrado
    public static final Color INATIVO_TEXTO = new Color(0x777777);

    private Cores() {
    }
}
