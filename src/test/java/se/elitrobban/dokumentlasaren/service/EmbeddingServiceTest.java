package se.elitrobban.dokumentlasaren.service;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EmbeddingServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();

    // En vektor med 1024 tal som alla är value, som JSON
    private static String vector(double value) {
        return "[" + String.join(",", Collections.nCopies(EmbeddingService.DIMENSIONS, String.valueOf(value))) + "]";
    }

    @Test
    void vektorernaSorterasEfterIndex() {
        String json = """
                {"object":"list","data":[
                  {"object":"embedding","embedding":%s,"index":1},
                  {"object":"embedding","embedding":%s,"index":0}
                ],"model":"voyage-4","usage":{"total_tokens":10}}
                """.formatted(vector(0.2), vector(0.1));

        List<List<Double>> vectors = EmbeddingService.parseEmbeddings(mapper, json, 2);

        assertEquals(0.1, vectors.get(0).getFirst());
        assertEquals(0.2, vectors.get(1).getFirst());
        assertEquals(EmbeddingService.DIMENSIONS, vectors.get(0).size());
    }

    @Test
    void felAntalVektorerGerUndantag() {
        String json = """
                {"data":[{"embedding":%s,"index":0}]}
                """.formatted(vector(0.1));
        assertThrows(EmbeddingException.class, () -> EmbeddingService.parseEmbeddings(mapper, json, 2));
    }

    @Test
    void felStorlekGerUndantag() {
        String json = """
                {"data":[{"embedding":[0.1,0.2,0.3],"index":0}]}
                """;
        assertThrows(EmbeddingException.class, () -> EmbeddingService.parseEmbeddings(mapper, json, 1));
    }

    @Test
    void ogiltigJsonGerUndantag() {
        assertThrows(EmbeddingException.class, () -> EmbeddingService.parseEmbeddings(mapper, "inte json", 1));
    }

    @Test
    void saknadNyckelGerUndantagUtanAnrop() {
        EmbeddingService service = new EmbeddingService("", "voyage-4");
        EmbeddingException e = assertThrows(EmbeddingException.class, () -> service.embedQuery("volvo"));
        assertTrue(e.getMessage().contains("VOYAGE_API_KEY"));
    }
}
