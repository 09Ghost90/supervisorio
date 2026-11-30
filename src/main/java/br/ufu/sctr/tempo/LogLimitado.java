package br.ufu.sctr.tempo;

import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

// Limita quantas mensagens de um mesmo tipo vão para o log por segundo.
// Uma rajada de pacotes inválidos a 1.000/s geraria 1.000 linhas/s de log; com o limite,
// passam as primeiras N de cada segundo e depois uma linha "X mensagens suprimidas".
// A mensagem é um Supplier: se for suprimida, a String nem é montada (menos lixo para o GC).
public final class LogLimitado {

    private final Logger log;
    private final int maxPorSegundo;
    private long inicioJanelaNs = System.nanoTime();
    private int nestaJanela;
    private long suprimidas;

    public LogLimitado(Logger log, int maxPorSegundo) {
        this.log = log;
        this.maxPorSegundo = maxPorSegundo;
    }

    public synchronized void registrar(Level nivel, Supplier<String> mensagem) {
        long agora = System.nanoTime();
        if (agora - inicioJanelaNs >= 1_000_000_000L) {
            if (suprimidas > 0) {
                log.log(nivel, "(" + suprimidas + " mensagens semelhantes suprimidas no último segundo)");
            }
            inicioJanelaNs = agora;
            nestaJanela = 0;
            suprimidas = 0;
        }
        if (nestaJanela < maxPorSegundo) {
            nestaJanela++;
            log.log(nivel, mensagem);
        } else {
            suprimidas++;
        }
    }
}
