package se.elitrobban.dokumentlasaren.model;

import java.util.List;

/**
 * AI-svaret på en fråga.
 *
 * @param available false om GROQ_API_KEY saknas; då visar sidan ingen svarsruta
 * @param text      svaret, med hänvisningar som [1] till källorna
 * @param sources   filerna som modellen fick läsa, i nummerordning
 * @param model     modellen som skrev svaret
 * @param cache     "HIT" om svaret kom från Redis, "MISS" om det skrevs nu
 * @param error     felmeddelande om inget svar kunde skrivas, annars null
 */
public record AnswerResponse(boolean available, String text, List<Source> sources, String model, String cache,
                             String error) {

    /** Källa nummer [number] i svaret. */
    public record Source(int number, String file) {}

    public static AnswerResponse unavailable() {
        return new AnswerResponse(false, null, List.of(), null, null, null);
    }

    public static AnswerResponse failed(String error) {
        return new AnswerResponse(true, null, List.of(), null, null, error);
    }

    public AnswerResponse withCache(String cache) {
        return new AnswerResponse(available, text, sources, model, cache, error);
    }
}
