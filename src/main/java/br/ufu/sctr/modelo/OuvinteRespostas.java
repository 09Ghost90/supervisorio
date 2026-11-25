package br.ufu.sctr.modelo;

// Avisa quem enviou um comando quando a resposta chega pela porta 5300.
// É chamado na thread do modelo: a implementação tem de ser rápida e thread-safe.
public interface OuvinteRespostas {

    // 102/11: resposta de uma chave ao 102/10.
    void respostaChave(int idChave, String idComando, String resultado);

    // 100/12: resposta de um MU ao 100/11 (v1.1). Pode ficar vazio se a parametrização não for feita.
    default void respostaMU(int idMU, int idRequisicao, boolean aceito, String motivo) {
    }
}
