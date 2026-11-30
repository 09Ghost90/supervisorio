package br.ufu.sctr.modelo;

import br.ufu.sctr.pacote.Cabecalho;
import br.ufu.sctr.pacote.Pacote;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.logging.Logger;

// Quem está mandando pacotes, e com que qualidade temporal.
//
// É chamado pela THREAD DE LEITURA, na ordem exata de chegada de cada conexão, ANTES da fila.
// Isso é importante com duas filas: um 1/1 do MU 3 pode passar na frente de um 99/1 do MU 3
// dentro do M3, mas o seq já foi conferido aqui, na ordem certa. Duplicados nem entram na fila.
//
// Também mede aqui, porque é o ponto mais próximo da rede:
//  - offset de relógio por emissor (mínimo de recebidoEm - ts);
//  - intervalo e jitter entre 99/1 consecutivos de cada MU.
public class RegistroEmissores {

    private static final Logger LOG = Logger.getLogger(RegistroEmissores.class.getName());

    // Contrato, seção 3: 3 s sem nenhum pacote = emissor desconectado.
    public static final long TIMEOUT_EMISSOR_MS = 3000;

    private final Map<String, EstadoEmissor> emissores = new ConcurrentSkipListMap<>();

    // Dados internos de um emissor. Cada um tem a sua trava (synchronized): conexões diferentes
    // mexem em emissores diferentes e não disputam entre si.
    private static final class EstadoEmissor {
        final String modulo;
        final int idOrigem;
        long ultimoRecebimentoMs;
        long ultimoRecebimentoNs;
        long ultimoSeq = -1;
        long perdidos, duplicados, descartadosFila;

        // offset: mínimo de (recebidoEm - ts) na janela atual e o da última janela fechada
        long minAtrasoJanela = Long.MAX_VALUE;
        Long offsetMs = null;
        boolean avisouOffset = false;

        // jitter dos 99/1 (algoritmo de Welford: média e variância sem guardar as amostras)
        long ultimo991Ns = 0;
        long nInt;
        double mediaInt, m2Int, maxInt;
        double intervaloMedioMs = Double.NaN, intervaloMaxMs = Double.NaN, jitterMs = Double.NaN;

        EstadoEmissor(String modulo, int idOrigem) {
            this.modulo = modulo;
            this.idOrigem = idOrigem;
        }

        synchronized boolean registrar(Pacote p) {
            Cabecalho cab = p.cabecalho();
            ultimoRecebimentoMs = p.recebidoEm();
            ultimoRecebimentoNs = p.recebidoNs();

            long seq = cab.seq();
            if (ultimoSeq >= 0) {
                if (seq == ultimoSeq) {
                    duplicados++;
                    return false; // processa uma única vez (Contrato, seção 8)
                }
                if (seq < ultimoSeq) {
                    // seq voltou: o emissor reiniciou. Recomeça a contagem a partir daqui.
                    LOG.info("Emissor " + modulo + ":" + idOrigem + " reiniciou o seq (" + ultimoSeq + " -> " + seq + ")");
                    ultimo991Ns = 0;
                } else if (seq > ultimoSeq + 1) {
                    perdidos += seq - ultimoSeq - 1; // lacuna no seq = pacotes perdidos antes de chegar
                }
            }
            ultimoSeq = seq;

            // Offset: o menor atraso observado é o que tem menos fila de rede, então
            // min(recebidoEm - ts) ≈ diferença dos relógios + atraso mínimo da rede.
            long atraso = p.recebidoEm() - cab.ts();
            if (atraso < minAtrasoJanela) {
                minAtrasoJanela = atraso;
            }

            // Jitter: só entre 99/1 seguidos. Um 99/2 (modo evento) interrompe a sequência.
            if ("99/1".equals(cab.tipo())) {
                if (ultimo991Ns != 0) {
                    double intervaloMs = (p.recebidoNs() - ultimo991Ns) / 1e6;
                    nInt++;
                    double delta = intervaloMs - mediaInt;
                    mediaInt += delta / nInt;
                    m2Int += delta * (intervaloMs - mediaInt);
                    maxInt = Math.max(maxInt, intervaloMs);
                }
                ultimo991Ns = p.recebidoNs();
            } else if ("99/2".equals(cab.tipo())) {
                ultimo991Ns = 0;
            }
            return true;
        }

        // A cada 10 s: o que foi medido na janela vira o valor exibido, e começa outra janela.
        synchronized void fecharJanela() {
            if (minAtrasoJanela != Long.MAX_VALUE) {
                offsetMs = minAtrasoJanela;
                boolean alto = Math.abs(offsetMs) > Emissor.LIMITE_OFFSET_MS;
                if (alto && !avisouOffset) {
                    LOG.warning("Relógio do emissor " + modulo + ":" + idOrigem + " difere ~" + offsetMs
                            + " ms do relógio do M3 (limite " + Emissor.LIMITE_OFFSET_MS + " ms). Verifique o NTP.");
                }
                avisouOffset = alto;
            }
            minAtrasoJanela = Long.MAX_VALUE;
            if (nInt > 0) {
                intervaloMedioMs = mediaInt;
                intervaloMaxMs = maxInt;
                jitterMs = nInt > 1 ? Math.sqrt(m2Int / (nInt - 1)) : 0;
            }
            nInt = 0;
            mediaInt = m2Int = maxInt = 0;
        }

        synchronized Emissor retrato(long agoraNs) {
            long idadeMs = (agoraNs - ultimoRecebimentoNs) / 1_000_000;
            // Antes do primeiro fechamento de janela, mostra o que já foi medido.
            Long offset = offsetMs != null ? offsetMs : (minAtrasoJanela != Long.MAX_VALUE ? minAtrasoJanela : null);
            double med = intervaloMedioMs, max = intervaloMaxMs, jit = jitterMs;
            if (Double.isNaN(med) && nInt > 0) {
                med = mediaInt;
                max = maxInt;
                jit = nInt > 1 ? Math.sqrt(m2Int / (nInt - 1)) : 0;
            }
            return new Emissor(modulo, idOrigem, ultimoRecebimentoMs, idadeMs, ultimoSeq, perdidos, duplicados,
                    descartadosFila, idadeMs <= TIMEOUT_EMISSOR_MS, offset, med, max, jit);
        }
    }

    // Devolve false se o pacote for repetido (não deve entrar na fila).
    public boolean registrar(Pacote p) {
        Cabecalho cab = p.cabecalho();
        EstadoEmissor e = emissores.computeIfAbsent(cab.modulo() + ":" + cab.idOrigem(),
                k -> new EstadoEmissor(cab.modulo(), cab.idOrigem()));
        return e.registrar(p);
    }

    // Uma medida deste emissor foi descartada pelo M3 (fila de medidas cheia).
    public void contarDescarte(Cabecalho cab) {
        EstadoEmissor e = emissores.get(cab.modulo() + ":" + cab.idOrigem());
        if (e != null) {
            synchronized (e) {
                e.descartadosFila++;
            }
        }
    }

    public void fecharJanela() {
        for (EstadoEmissor e : emissores.values()) {
            e.fecharJanela();
        }
    }

    public List<Emissor> retrato(long agoraNs) {
        List<Emissor> lista = new ArrayList<>(emissores.size());
        for (EstadoEmissor e : emissores.values()) {
            lista.add(e.retrato(agoraNs));
        }
        return lista;
    }
}
