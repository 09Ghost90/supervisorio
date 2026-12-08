package br.ufu.sctr.rede;

import br.ufu.sctr.tempo.Latencias;
import br.ufu.sctr.tempo.Prioridades;
import br.ufu.sctr.tempo.Tarefas;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

// Comando manual de chave (RF09). Uma conexão com a porta 5600 por chave; envia o 102/10,
// espera o 102/11 por 50 ms e reenvia o MESMO idComando, até 3 envios (contrato v1.1).
// O 102/11 chega pela porta 5300, passa pelo modelo e o modelo chama confirmar().
//
// Tempo real: é a única tarefa FIRM do módulo (τ5). Prazos:
//  - meta do contrato: 102/11 em até 100 ms (cobre o 1º e o 2º envio);
//  - prazo para declarar a chave INDEFINIDA: 3 envios x 50 ms = 150 ms depois do 1º envio.
// O 102/11 viaja pela fila de EVENTOS (prioritária), então não espera atrás das medidas.
// O tempo de resposta (1º envio -> 102/11 aplicado) é medido com nanoTime em Latencias.COMANDO.
public class GerenciadorComandos {

    private static final Logger LOG = Logger.getLogger(GerenciadorComandos.class.getName());

    public static final int PORTA_CHAVES = 5600;
    public static final int TIMEOUT_MS = 50;
    public static final int MAX_ENVIOS = 3;
    public static final int META_RESPOSTA_MS = 100;                     // contrato, seção 7
    public static final int PRAZO_INDEFINIDA_MS = TIMEOUT_MS * MAX_ENVIOS; // 150 ms

    public enum Situacao {
        PENDENTE, EXECUTADO, JA_NO_ESTADO, REJEITADO, SEM_RESPOSTA
    }

    // Último comando de cada chave, para a tela mostrar.
    // ts = hora de parede (para comparar com o ts do 102/1); enviadoNs = relógio monotônico (para medir).
    public record Comando(String idComando, int idChave, String acao, Situacao situacao, int envios, long ts,
                          long enviadoNs) {
        Comando com(Situacao nova, int novosEnvios) {
            return new Comando(idComando, idChave, acao, nova, novosEnvios, ts, enviadoNs);
        }

        boolean aguardando(String id) {
            return idComando.equals(id) && (situacao == Situacao.PENDENTE || situacao == Situacao.SEM_RESPOSTA);
        }
    }

    private volatile String host;
    private final Map<Integer, ConexaoCliente> conexoes = new ConcurrentHashMap<>();
    private final Map<Integer, Comando> ultimos = new ConcurrentHashMap<>();
    private final AtomicLong contador = new AtomicLong();
    private final ScheduledExecutorService agenda = Executors.newSingleThreadScheduledExecutor(
            r -> Prioridades.thread(r, "comandos", Prioridades.COMANDOS));
    private volatile boolean ativo = false;

    public GerenciadorComandos(String host) {
        this.host = host == null ? "" : host.trim();
    }

    public String host() {
        return host;
    }

    // Troca o IP das chaves com o programa rodando (menu "Conexões"). As conexões abertas
    // são fechadas e refeitas com o IP novo. Vazio = sem IP: não tenta conectar.
    public synchronized void trocarHost(String novo) {
        String h = novo == null ? "" : novo.trim();
        if (h.equals(host)) {
            return;
        }
        host = h;
        LOG.info("IP das chaves (5600) trocado para " + (h.isEmpty() ? "(sem IP)" : h));
        for (Integer id : List.copyOf(conexoes.keySet())) {
            conexoes.compute(id, (k, antiga) -> {
                if (antiga != null) {
                    antiga.parar();
                }
                ConexaoCliente c = new ConexaoCliente(h, PORTA_CHAVES, "chave-" + k);
                c.iniciar();
                return c;
            });
        }
    }

    // Quantas conexões 5600 estão abertas agora (para o indicador da tela).
    public int quantasConectadas() {
        return (int) conexoes.values().stream().filter(ConexaoCliente::conectada).count();
    }

    public void iniciar() {
        ativo = true;
    }

    // Fecha todas as conexões com as chaves (botão Parar).
    public synchronized void parar() {
        ativo = false;
        conexoes.values().forEach(ConexaoCliente::parar);
        conexoes.clear();
    }

    // Abre a conexão com a chave na primeira vez que ela aparece num 102/1.
    public synchronized void conhecerChave(int idChave) {
        if (!ativo) {
            return;
        }
        conexoes.computeIfAbsent(idChave, id -> {
            ConexaoCliente c = new ConexaoCliente(host, PORTA_CHAVES, "chave-" + id);
            c.iniciar();
            return c;
        });
    }

    public boolean conectada(int idChave) {
        ConexaoCliente c = conexoes.get(idChave);
        return c != null && c.conectada();
    }

    public List<Integer> chavesConhecidas() {
        return List.copyOf(conexoes.keySet());
    }

    public Comando ultimo(int idChave) {
        return ultimos.get(idChave);
    }

    // Chamado pela tela. Devolve null se o comando foi aceito para envio, ou o motivo da recusa.
    public String comandar(int idChave, String acao) {
        if (!conectada(idChave)) {
            return "Chave " + idChave + " sem conexão na porta " + PORTA_CHAVES + ": comando não enviado.";
        }
        Comando atual = ultimos.get(idChave);
        if (atual != null && atual.situacao() == Situacao.PENDENTE) {
            return "Chave " + idChave + " já tem um comando pendente.";
        }
        String idComando = Envio.MODULO + "-" + contador.incrementAndGet();
        ultimos.put(idChave, new Comando(idComando, idChave, acao, Situacao.PENDENTE, 0,
                System.currentTimeMillis(), System.nanoTime()));
        LOG.info("Comando " + idComando + ": " + acao + " chave " + idChave);
        agenda.execute(() -> tentar(idComando, idChave, acao));
        return null;
    }

    // Um envio do 102/10. Agenda a próxima tentativa para daqui a 50 ms.
    private void tentar(String idComando, int idChave, String acao) {
        long t0 = Tarefas.COMANDO.inicio();
        try {
            tentarUmaVez(idComando, idChave, acao);
        } finally {
            Tarefas.COMANDO.fim(t0);
        }
    }

    private void tentarUmaVez(String idComando, int idChave, String acao) {
        Comando atual = ultimos.get(idChave);
        if (atual == null || !idComando.equals(atual.idComando()) || atual.situacao() != Situacao.PENDENTE) {
            return; // já respondido
        }
        if (atual.envios() >= MAX_ENVIOS) {
            ultimos.computeIfPresent(idChave, (k, c) ->
                    c.idComando().equals(idComando) && c.situacao() == Situacao.PENDENTE
                            ? c.com(Situacao.SEM_RESPOSTA, c.envios()) : c);
            LOG.warning("Comando " + idComando + " sem 102/11 após " + MAX_ENVIOS + " envios: chave "
                    + idChave + " INDEFINIDA");
            return;
        }
        ConexaoCliente c = conexoes.get(idChave);
        boolean enviado = c != null && c.enviar("102/10", n -> {
            n.put("idComando", idComando);
            n.put("idChave", idChave);
            n.put("acao", acao);
            n.put("origemComando", "OPERADOR");
            n.put("idEvento", "");
            n.put("tsMedida", 0L);
        });
        if (!enviado) {
            LOG.warning("Comando " + idComando + ": envio falhou (conexão caída)");
        }
        ultimos.computeIfPresent(idChave, (k, cmd) ->
                cmd.idComando().equals(idComando) && cmd.situacao() == Situacao.PENDENTE
                        ? cmd.com(Situacao.PENDENTE, cmd.envios() + 1) : cmd);
        agenda.schedule(() -> tentar(idComando, idChave, acao), TIMEOUT_MS, TimeUnit.MILLISECONDS);
    }

    // Chamado pela thread do modelo ao aplicar um 102/11.
    public void confirmar(int idChave, String idComando, String resultado) {
        Situacao s = switch (resultado) {
            case "EXECUTADO" -> Situacao.EXECUTADO;
            case "JA_NO_ESTADO" -> Situacao.JA_NO_ESTADO;
            case "REJEITADO" -> Situacao.REJEITADO;
            default -> null;
        };
        if (s == null) {
            LOG.warning("102/11 com resultado desconhecido: " + resultado);
            return;
        }
        Comando atual = ultimos.get(idChave);
        if (atual != null && atual.aguardando(idComando)) {
            long ns = System.nanoTime() - atual.enviadoNs();
            Latencias.COMANDO.registrarNs(ns);
            long ms = ns / 1_000_000;
            if (ms > META_RESPOSTA_MS) {
                LOG.warning("Comando " + idComando + ": 102/11 em " + ms + " ms (meta " + META_RESPOSTA_MS + " ms)");
            }
        }
        ultimos.computeIfPresent(idChave, (k, c) -> c.aguardando(idComando) ? c.com(s, c.envios()) : c);
        if (s == Situacao.REJEITADO) {
            LOG.warning("Comando " + idComando + " REJEITADO pela chave " + idChave);
        }
    }
}
