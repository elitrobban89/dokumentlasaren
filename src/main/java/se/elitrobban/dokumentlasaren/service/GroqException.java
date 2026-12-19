package se.elitrobban.dokumentlasaren.service;

/** Groq gick inte att nå eller gav inget svar. */
public class GroqException extends RuntimeException {

    public GroqException(String message) {
        super(message);
    }
}
