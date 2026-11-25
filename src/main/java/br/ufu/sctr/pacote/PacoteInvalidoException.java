package br.ufu.sctr.pacote;

// Lançada quando uma linha não é um pacote válido; a mensagem diz o motivo
public class PacoteInvalidoException extends Exception {
    public PacoteInvalidoException(String motivo) {
        super(motivo);
    }
    
}
