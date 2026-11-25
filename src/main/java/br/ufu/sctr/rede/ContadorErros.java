package br.ufu.sctr.rede;

import java.util.concurrent.atomic.AtomicLong;

// Contadores de problemas de recepção (RNF04). Várias threads somam ao mesmo tempo.
// por isso AtomicLong. A tela lê estes números no rodapé (feito na etapa 7).
public class ContadorErros {
    
    private final AtomicLong invalidos = new AtomicLong();
    private final AtomicLong descartadosFilaCheia = new AtomicLong();

    // Incrementa o contador atomicamente e retorna o novo valor.
    // Ex: Invalidos = 5 -> Executa incrementAndGet -> Invalidos = 6 -> Invalidos retorna 6.
    public long somarInvalido() {
        return invalidos.incrementAndGet();
    }

    public long somarFilaCheia() {
        return descartadosFilaCheia.incrementAndGet();
    }

    public long invalidos() {
        return invalidos.get();
    }

    public long descartadosFilaCheia() {
        return descartadosFilaCheia.get();
    }

}