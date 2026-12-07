package br.ufu.sctr.modelo;

// Uma condição do Módulo 4 que foi atendida (104/1, opcional, v1.1).
// O 104/1 é pontual: o Módulo 4 não avisa quando a condição deixa de ser atendida. Por isso o aviso
// fica ativo (laranja, prioridade 2) só por APAGA_MS depois de chegar. Como o Módulo 4 manda no
// máximo um 104/1 a cada 100 ms por (condição, origem), 2 s sem aviso novo = 20 janelas sem disparo.
public record CondicaoAtendida(int idCondicao, String descricao, String tipoDisparo,
                               String moduloDisparo, int idOrigemDisparo, long seqDisparo, long ts,
                               long recebidoMs) {

    public static final long APAGA_MS = 2_000;

    // recebidoMs é o relógio local da chegada (não o ts do emissor), para não depender do NTP.
    public boolean ativo(long agoraMs) {
        return agoraMs - recebidoMs < APAGA_MS;
    }
}
