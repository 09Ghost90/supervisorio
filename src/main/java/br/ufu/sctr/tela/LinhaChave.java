package br.ufu.sctr.tela;

import br.ufu.sctr.modelo.EstadoChave;
import br.ufu.sctr.rede.GerenciadorComandos.Comando;
import br.ufu.sctr.rede.GerenciadorComandos.Situacao;

// Uma linha da área 4: o estado confirmado, o último comando do operador, a conexão 5600 e a
// idade do estado (há quanto tempo chegou o último 102/1 ou 102/11, arredondada a 100 ms).
public record LinhaChave(EstadoChave estado, Comando comando, boolean conectada, long idadeMs) {

    public int idChave() {
        return estado.idChave();
    }

    // Comando sem resposta depois do último estado confirmado = chave INDEFINIDA (RF09, passo 3).
    public boolean semResposta() {
        return comando != null && comando.situacao() == Situacao.SEM_RESPOSTA && comando.ts() >= estado.ts();
    }

    public boolean pendente() {
        return comando != null && comando.situacao() == Situacao.PENDENTE;
    }

    // Qualidade do dado (ISA-101): sem 102/1 há mais de 2 s, o último estado não vale mais.
    public boolean desconhecida() {
        return idadeMs > EstadoChave.VALIDADE_MS;
    }

    public String estadoExibido() {
        if (semResposta()) {
            return "INDEFINIDA";
        }
        if (desconhecida()) {
            return "DESCONHECIDA (último: " + estado.estado() + ")";
        }
        return estado.emManutencao() ? estado.estado() + " (em manutenção)" : estado.estado();
    }

    public String idadeExibida() {
        return String.format("%.1f s", idadeMs / 1000.0);
    }

    public String comandoExibido() {
        if (comando == null) {
            return "";
        }
        return comando.acao() + " " + comando.idComando() + ": " + comando.situacao()
                + (comando.situacao() == Situacao.PENDENTE ? " (" + comando.envios() + "/3)" : "");
    }
}
