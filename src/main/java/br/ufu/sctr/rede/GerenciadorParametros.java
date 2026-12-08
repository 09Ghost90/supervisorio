package br.ufu.sctr.rede;

import br.ufu.sctr.tempo.Prioridades;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

// Parametrização remota do MU (RF08, v1.1): envia 100/11 à porta 5100 do MU, espera o
// 100/12 por 100 ms e reenvia o mesmo idRequisicao, até 3 envios. O 100/12 chega pela 5300.
public class GerenciadorParametros {

    private static final Logger LOG = Logger.getLogger(GerenciadorParametros.class.getName());

    public static final int PORTA_MU = 5100;
    public static final int TIMEOUT_MS = 100;
    public static final int MAX_ENVIOS = 3;

    public enum Situacao { PENDENTE, ACEITO, RECUSADO, SEM_RESPOSTA }

    public record Requisicao(int idRequisicao, int idMU, String parametro, double valor,
                             Situacao situacao, int envios, String motivo) {
        Requisicao com(Situacao s, int e, String m) {
            return new Requisicao(idRequisicao, idMU, parametro, valor, s, e, m);
        }
    }

    private final Map<Integer, ConexaoCliente> conexoes = new ConcurrentHashMap<>();
    private final Map<Integer, Requisicao> requisicoes = new ConcurrentHashMap<>();
    private final AtomicInteger contador = new AtomicInteger();
    private final ScheduledExecutorService agenda = Executors.newSingleThreadScheduledExecutor(
            r -> Prioridades.thread(r, "parametros", Prioridades.CLIENTES));

    // IP dos MUs: começa com -Dsctr.hostMU (padrão localhost) e pode ser trocado pela tela.
    // -Dsctr.hostMU.<idMU>=... vale para um MU só, até o operador trocar o IP pela tela.
    private volatile String hostGlobal = System.getProperty("sctr.hostMU", "localhost").trim();
    private volatile boolean trocadoPelaTela = false;

    private String host(int idMU) {
        return trocadoPelaTela ? hostGlobal : System.getProperty("sctr.hostMU." + idMU, hostGlobal);
    }

    public String host() {
        return hostGlobal;
    }

    // Troca o IP dos MUs com o programa rodando (menu "Conexões"). As conexões 5100 abertas
    // são fechadas e refeitas com o IP novo. Vazio = sem IP: não tenta conectar.
    public synchronized void trocarHost(String novo) {
        String h = novo == null ? "" : novo.trim();
        if (h.equals(hostGlobal) && trocadoPelaTela) {
            return;
        }
        hostGlobal = h;
        trocadoPelaTela = true;
        LOG.info("IP dos MUs (5100) trocado para " + (h.isEmpty() ? "(sem IP)" : h));
        for (Integer id : List.copyOf(conexoes.keySet())) {
            conexoes.compute(id, (k, antiga) -> {
                if (antiga != null) {
                    antiga.parar();
                }
                ConexaoCliente c = new ConexaoCliente(h, PORTA_MU, "mu-" + k);
                c.iniciar();
                return c;
            });
        }
    }

    public int quantosConhecidos() {
        return conexoes.size();
    }

    public int quantosConectados() {
        return (int) conexoes.values().stream().filter(ConexaoCliente::conectada).count();
    }

    public synchronized void parar() {
        conexoes.values().forEach(ConexaoCliente::parar);
        conexoes.clear();
    }

    // Abre a conexão 5100 do MU assim que ele aparece, para o heartbeat 1/1 sair desde o
    // início, e não só depois do primeiro 100/11.
    public void conhecerMU(int idMU) {
        conexao(idMU);
    }

    private synchronized ConexaoCliente conexao(int idMU) {
        return conexoes.computeIfAbsent(idMU, id -> {
            ConexaoCliente nova = new ConexaoCliente(host(id), PORTA_MU, "mu-" + id);
            nova.iniciar();
            return nova;
        });
    }

    // Devolve o idRequisicao (para a tela acompanhar a resposta).
    public int enviar(int idMU, String parametro, double valor) {
        ConexaoCliente c = conexao(idMU);
        int id = contador.incrementAndGet();
        requisicoes.put(id, new Requisicao(id, idMU, parametro, valor, Situacao.PENDENTE, 0, ""));
        // A conexão pode estar abrindo agora: a primeira tentativa espera um pouco.
        agenda.schedule(() -> tentar(id, c), c.conectada() ? 0 : 600, TimeUnit.MILLISECONDS);
        return id;
    }

    public Requisicao requisicao(int id) {
        return requisicoes.get(id);
    }

    private void tentar(int id, ConexaoCliente c) {
        Requisicao r = requisicoes.get(id);
        if (r == null || r.situacao() != Situacao.PENDENTE) {
            return;
        }
        if (r.envios() >= MAX_ENVIOS) {
            requisicoes.computeIfPresent(id, (k, x) -> x.situacao() == Situacao.PENDENTE
                    ? x.com(Situacao.SEM_RESPOSTA, x.envios(), "sem 100/12 após 3 envios") : x);
            LOG.warning("100/11 #" + id + " ao MU " + r.idMU() + " sem resposta");
            return;
        }
        c.enviar("100/11", n -> {
            n.put("idRequisicao", id);
            n.put("idMU", r.idMU());
            n.put("parametro", r.parametro());
            n.put("valor", r.valor());
        });
        requisicoes.computeIfPresent(id, (k, x) -> x.situacao() == Situacao.PENDENTE
                ? x.com(Situacao.PENDENTE, x.envios() + 1, "") : x);
        agenda.schedule(() -> tentar(id, c), TIMEOUT_MS, TimeUnit.MILLISECONDS);
    }

    // Chamado pela thread do modelo ao aplicar um 100/12.
    public void confirmar(int idMU, int idRequisicao, boolean aceito, String motivo) {
        requisicoes.computeIfPresent(idRequisicao, (k, r) -> r.idMU() == idMU && r.situacao() != Situacao.ACEITO
                ? r.com(aceito ? Situacao.ACEITO : Situacao.RECUSADO, r.envios(), motivo) : r);
    }
}
