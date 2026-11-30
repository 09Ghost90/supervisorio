package br.ufu.sctr.modelo;

// Situação de um emissor (módulo + idOrigem) no momento em que o retrato foi tirado.
//  idadeMs            há quanto tempo chegou o último pacote dele (relógio monotônico desta máquina)
//  perdidos           lacunas no seq: pacotes que se perderam ANTES de chegar (rede/emissor)
//  descartadosFila    medidas dele que o próprio M3 descartou com a fila de medidas cheia
//  offsetMs           estimativa de (relógio daqui - relógio dele) + atraso mínimo da rede:
//                     o menor (recebidoEm - ts) dos últimos 10 s. null = ainda sem amostra.
//  intervaloMedioMs,  entre 99/1 consecutivos (só MUs); NaN se não houver
//  intervaloMaxMs,
//  jitterMs           desvio padrão desses intervalos
public record Emissor(String modulo, int idOrigem, long ultimoRecebimento, long idadeMs, long ultimoSeq,
                      long perdidos, long duplicados, long descartadosFila, boolean conectado,
                      Long offsetMs, double intervaloMedioMs, double intervaloMaxMs, double jitterMs) {

    // Contrato, seção 2: máquinas sincronizadas por NTP. Mais que isso indica relógio fora.
    public static final long LIMITE_OFFSET_MS = 10;
    // Contrato, seção 5: 99/1 no máximo a cada 100 ms. Tolerância de 10 ms.
    public static final double LIMITE_INTERVALO_99_1_MS = 110;

    public String chave() {
        return modulo + ":" + idOrigem;
    }

    public boolean offsetAlto() {
        return offsetMs != null && Math.abs(offsetMs) > LIMITE_OFFSET_MS;
    }

    public boolean intervaloAlto() {
        return !Double.isNaN(intervaloMaxMs) && intervaloMaxMs > LIMITE_INTERVALO_99_1_MS;
    }
}
