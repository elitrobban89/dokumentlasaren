package se.elitrobban.dokumentlasaren.model;

import java.util.List;

/**
 * Svaret på en sökning.
 *
 * @param type       "text" eller "vektor"
 * @param query      frågan
 * @param hits       träffarna, bästa först
 * @param cache      "HIT" om svaret kom från Redis, "MISS" om sökningen kördes
 * @param ttlSeconds sekunder kvar i cachen vid HIT, annars null
 * @param error      felmeddelande om sökningen inte gick att köra, annars null
 */
public record SearchResponse(String type, String query, List<Hit> hits, String cache, Long ttlSeconds,
                             String error) {

    public static SearchResponse failed(String type, String query, String error) {
        return new SearchResponse(type, query, List.of(), null, null, error);
    }
}
