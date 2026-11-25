package br.ufu.sctr;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

// Configura o log do programa: console + arquivo em logs/, com rotação para não encher o disco.
public final class ConfigLog {
    
    private static final String PASTA = "logs";
    private static final int TAMANHO_MAX_BYTES = 5 * 1024 * 1024;
    private static final int QUANTIDADE_ARQUIVOS = 3;

    private ConfigLog() {

    }

    public static void configurar() {
        // Uma linha por registro: data hora.ms NÍVEL origem: mensagem
        System.setProperty("java.util.logging.SimpleFormatter.format", "%1$tF %1$tT.%1$tL %4$s [%3$s] %5$s%6$s%n");

        Logger raiz = Logger.getLogger("");
        try {
            Files.createDirectories(Path.of(PASTA));
            FileHandler arquivo = new FileHandler(PASTA + "/supervisorio-%g.log", TAMANHO_MAX_BYTES, QUANTIDADE_ARQUIVOS, true);
            arquivo.setFormatter(new SimpleFormatter());
            arquivo.setLevel(Level.INFO);
            raiz.addHandler(arquivo);
        } catch (IOException e) {
            raiz.warning("Não foi possível criar o arquivo de log, seguindo só no console: " + e.getMessage());
        }
        // O console já vem configurado pelo Java, só trocamos o formato dele também.
        for (var h : raiz.getHandlers()) {
            h.setFormatter(new SimpleFormatter());
        }
    }
}
