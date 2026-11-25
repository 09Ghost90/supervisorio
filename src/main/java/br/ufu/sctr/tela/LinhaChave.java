package br.ufu.sctr.tela;

import br.ufu.sctr.modelo.EstadoChave;
import br.ufu.sctr.rede.GerenciadorComandos.Comando;
import br.ufu.sctr.rede.GerenciadorComandos.Situacao;

// Uma linha da área 4: o estado confirmado, o último comando do operador e a conexão 5600.
public record LinhaChave(EstadoChave estado, Comando comando, boolean conectada) {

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

    public String estadoExibido() {
        if (semResposta()) {
            return "INDEFINIDA";
        }
        return estado.emManutencao() ? estado.estado() + " (em manutenção)" : estado.estado();
    }

    public String comandoExibido() {
        if (comando == null) {
            return "";
        }
        return comando.acao() + " " + comando.idComando() + ": " + comando.situacao()
                + (comando.situacao() == Situacao.PENDENTE ? " (" + comando.envios() + "/3)" : "");
    }
}
