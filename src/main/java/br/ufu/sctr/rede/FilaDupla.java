package br.ufu.sctr.rede;

import br.ufu.sctr.pacote.Pacote;

import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

// Duas filas limitadas entre as threads de leitura e a thread do modelo:
//
//  - EVENTOS (prioritária): tudo que não é medida (1/1, 100/12, 101/x, 102/x, 103/2, 104/x).
//    Pequena e NUNCA descartada à toa: se lotar, a leitura espera até 100 ms (o TCP segura o emissor).
//    Exceção (v1.2): o aviso 104/1 só entra se a fila estiver abaixo da metade. O M4 pode mandar
//    até ~1.000 por segundo, e o total dessas ocorrências já vem no relatório 104/2 a cada 500 ms.
//  - MEDIDAS (99/1, 99/2): limitada pelo prazo. Se lotar, descarta a MAIS ANTIGA, porque um dado
//    velho já não cumpre a meta de 200 ms e o operador precisa do valor mais recente.
//
// A thread do modelo sempre esvazia a fila de eventos antes de pegar uma medida. Assim um 101/1
// ou um 102/11 nunca espera atrás de uma rajada de 99/2 (antes, com uma fila única de 10.000,
// podia esperar até 10 s).
//
// Por que 128 medidas: a 1.000 pacotes/s (1 MU em evento) + 90/s (9 MUs normais), 128 posições
// são ~115 ms de fila no pior caso. Somados aos 50 ms do tique e ao desenho, cabe nos 200 ms.
public class FilaDupla {

    //EVENTOS (256) NUNCA DESCARTA E SEMPRE ESVAZIA PRIMEIRO
    //MEDIDAS (128) SE LOTAR DESCARTA A MAIS ANTIGA

    public static final int CAPACIDADE_EVENTOS = 256;
    public static final int CAPACIDADE_MEDIDAS = 128;

    private final int capEventos;
    private final int capMedidas;
    private final ArrayDeque<Pacote> eventos;
    private final ArrayDeque<Pacote> medidas;

    private final ReentrantLock trava = new ReentrantLock();
    private final Condition naoVazia = trava.newCondition();
    private final Condition espacoEventos = trava.newCondition();

    public FilaDupla(int capEventos, int capMedidas) { // Fila Dupla (Prioridade)
        this.capEventos = capEventos;
        this.capMedidas = capMedidas;
        this.eventos = new ArrayDeque<>(capEventos);
        this.medidas = new ArrayDeque<>(capMedidas);
    }

    public static boolean ehMedida(String tipo) {
        return "99/1".equals(tipo) || "99/2".equals(tipo);
    }

    // Avisos que podem ficar de fora numa rajada, porque um relatório periódico os resume.
    public static boolean ehAvisoResumivel(String tipo) {
        return "104/1".equals(tipo);
    }

    // Coloca uma medida. Se a fila estiver cheia, tira a mais antiga e a devolve (para contar
    // o descarte no emissor dela); senão devolve null. Nunca bloqueia a thread de leitura.
    public Pacote colocarMedida(Pacote p) {
        trava.lock();
        try {
            Pacote descartada = null;
            if (medidas.size() >= capMedidas) {
                descartada = medidas.pollFirst();
            }
            medidas.addLast(p);
            naoVazia.signal();
            return descartada;
        } finally {
            trava.unlock();
        }
    }

    // Coloca um evento. Se a fila estiver cheia, espera até esperaMaxMs; devolve false se não coube.
    public boolean colocarEvento(Pacote p, long esperaMaxMs) throws InterruptedException {
        long restanteNs = TimeUnit.MILLISECONDS.toNanos(esperaMaxMs);
        trava.lock();
        try {
            while (eventos.size() >= capEventos) {
                if (restanteNs <= 0) {
                    return false;
                }
                restanteNs = espacoEventos.awaitNanos(restanteNs);
            }
            eventos.addLast(p);
            naoVazia.signal();
            return true;
        } finally {
            trava.unlock();
        }
    }

    // Tira o próximo pacote: primeiro eventos, depois medidas. Espera até timeoutMs; null se nada chegou.
    // O timeout existe para a thread do modelo "bater o coração" do watchdog mesmo sem pacotes.
    public Pacote tirar(long timeoutMs) throws InterruptedException {
        long restanteNs = TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        trava.lock();
        try {
            while (eventos.isEmpty() && medidas.isEmpty()) {
                if (restanteNs <= 0) {
                    return null;
                }
                restanteNs = naoVazia.awaitNanos(restanteNs);
            }
            Pacote p = eventos.pollFirst();
            if (p != null) {
                espacoEventos.signal();
                return p;
            }
            return medidas.pollFirst();
        } finally {
            trava.unlock();
        }
    }

    public int tamanhoEventos() {
        trava.lock();
        try {
            return eventos.size();
        } finally {
            trava.unlock();
        }
    }

    public int tamanhoMedidas() {
        trava.lock();
        try {
            return medidas.size();
        } finally {
            trava.unlock();
        }
    }

    public int capacidadeEventos() {
        return capEventos;
    }

    public int capacidadeMedidas() {
        return capMedidas;
    }
}
