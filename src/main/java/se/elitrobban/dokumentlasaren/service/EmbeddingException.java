package se.elitrobban.dokumentlasaren.service;

/** Voyage AI svarade inte, eller svarade med något oväntat. */
public class EmbeddingException extends RuntimeException {

    public EmbeddingException(String message) {
        super(message);
    }

    public EmbeddingException(String message, Throwable cause) {
        super(message, cause);
    }
}
