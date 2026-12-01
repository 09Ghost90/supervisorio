package br.ufu.sctr.rede;

import java.util.concurrent.atomic.AtomicLong;

// Contadores de problemas de recepção (RNF04). Várias threads somam ao mesmo tempo,
// por isso AtomicLong. A tela lê estes números no rodapé.
public class ContadorErros {

    private final AtomicLong invalidos = new AtomicLong();
    private final AtomicLong medidasDescartadas = new AtomicLong();
    private final AtomicLong eventosDescartados = new AtomicLong();
    private final AtomicLong avisos104Resumidos = new AtomicLong();

    // Incrementa o contador atomicamente e retorna o novo valor.
    public long somarInvalido() {
        return invalidos.incrementAndGet();
    }

    // Medida mais antiga tirada da fila de medidas cheia (descarte previsto, soft real-time).
    public long somarMedidaDescartada() {
        return medidasDescartadas.incrementAndGet();
    }

    // Evento que não coube na fila prioritária nem esperando 100 ms (não deveria acontecer).
    public long somarEventoDescartado() {
        return eventosDescartados.incrementAndGet();
    }

    // 104/1 não enfileirado porque a fila de eventos passou da metade (v1.2). Não se perde
    // informação: o total de ocorrências chega no 104/2 seguinte, em até 500 ms.
    public long somarAviso104Resumido() {
        return avisos104Resumidos.incrementAndGet();
    }

    public long avisos104Resumidos() {
        return avisos104Resumidos.get();
    }

    public long invalidos() {
        return invalidos.get();
    }

    public long medidasDescartadas() {
        return medidasDescartadas.get();
    }

    public long eventosDescartados() {
        return eventosDescartados.get();
    }
}
