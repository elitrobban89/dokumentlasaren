package se.elitrobban.dokumentlasaren;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Webbversionen av dokumentläsaren. Bygger på grupparbetet ithsjava26/grupp1-dokumentlasaren,
 * men kommandotolken är utbytt mot ett webb-API och Ollama mot Voyage AI.
 */
@SpringBootApplication
public class DokumentlasarenApplication {

    public static void main(String[] args) {
        SpringApplication.run(DokumentlasarenApplication.class, args);
    }
}
