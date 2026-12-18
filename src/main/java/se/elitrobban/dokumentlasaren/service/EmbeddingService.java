package se.elitrobban.dokumentlasaren.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Gör om text till vektorer med Voyage AI. Ersätter grupparbetets EmbeddingService, som
 * anropade Ollama (bge-m3) på den egna datorn.
 *
 * <p>Voyage vill veta om texten är en fråga eller ett dokument: "query" för frågan i
 * vektorsökningen och "document" för bitarna vid import. Vektorerna går ändå att jämföra.
 */
@Service
public class EmbeddingService {

    /** Antal tal per vektor. Samma som bge-m3, så vektorindexet ser ut som i grupparbetet. */
    public static final int DIMENSIONS = 1024;

    private static final String VOYAGE_URL = "https://api.voyageai.com/v1/embeddings";
    // Voyage tar högst 1 000 texter per anrop; 128 håller också anropet under tokentaket.
    private static final int BATCH_SIZE = 128;

    /**
     * Omförsök vid 429 (för många anrop), tillfälliga serverfel och nätverksfel.
     * Importen har råd att vänta, så den försöker fyra gånger och väntar upp till 20 s.
     * En besökare som söker ska inte stå och vänta, så frågan försöker bara en gång till.
     */
    record RetryPolicy(int maxAttempts, long maxDelayMs) {}

    static final RetryPolicy DOCUMENT_RETRY = new RetryPolicy(4, 20_000);
    static final RetryPolicy QUERY_RETRY = new RetryPolicy(2, 3_000);

    /** Väntan mellan försöken. Ett eget gränssnitt, så att testerna slipper vänta på riktigt. */
    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private final String apiKey;
    private final String model;
    private final URI url;
    private final Sleeper sleeper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final ObjectMapper mapper = new ObjectMapper();

    @Autowired
    public EmbeddingService(@Value("${voyage.api.key}") String apiKey,
                            @Value("${voyage.model}") String model) {
        this(apiKey, model, URI.create(VOYAGE_URL), Thread::sleep);
    }

    // För testerna: en egen adress och en väntan som inte sover
    EmbeddingService(String apiKey, String model, URI url, Sleeper sleeper) {
        this.apiKey = apiKey;
        this.model = model;
        this.url = url;
        this.sleeper = sleeper;
    }

    /** En vektor per bit, i samma ordning som texterna. Används vid import. */
    public List<List<Double>> embedDocuments(List<String> texts) {
        List<List<Double>> vectors = new ArrayList<>();
        for (int start = 0; start < texts.size(); start += BATCH_SIZE) {
            vectors.addAll(request(texts.subList(start, Math.min(texts.size(), start + BATCH_SIZE)),
                    "document", DOCUMENT_RETRY));
        }
        return vectors;
    }

    /** Vektorn för frågan i vektorsökningen. */
    public List<Double> embedQuery(String query) {
        return request(List.of(query), "query", QUERY_RETRY).getFirst();
    }

    private List<List<Double>> request(List<String> texts, String inputType, RetryPolicy retry) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new EmbeddingException("VOYAGE_API_KEY saknas.");
        }
        Map<String, Object> body = Map.of(
                "input", texts,
                "model", model,
                "input_type", inputType,
                "output_dimension", DIMENSIONS);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(url)
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                .build();

        try {
            for (int attempt = 1; ; attempt++) {
                boolean lastAttempt = attempt >= retry.maxAttempts();
                HttpResponse<String> response;
                try {
                    response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                } catch (IOException e) {
                    if (lastAttempt) {
                        throw new EmbeddingException("Kunde inte nå Voyage AI: " + e.getMessage(), e);
                    }
                    sleeper.sleep(retryDelayMs(attempt, null, retry.maxDelayMs()));
                    continue;
                }

                int status = response.statusCode();
                if (status == 200) {
                    return parseEmbeddings(mapper, response.body(), texts.size());
                }
                if (!isRetryable(status) || lastAttempt) {
                    throw new EmbeddingException("Voyage AI svarade med felkod " + status
                            + (attempt > 1 ? " efter " + attempt + " försök" : "") + ": " + shorten(response.body()));
                }
                sleeper.sleep(retryDelayMs(attempt,
                        response.headers().firstValue("Retry-After").orElse(null), retry.maxDelayMs()));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EmbeddingException("Avbruten medan Voyage AI anropades", e);
        }
    }

    /** 429 och tillfälliga serverfel går över. 400 och 401 blir inte bättre av ett nytt försök. */
    static boolean isRetryable(int status) {
        return status == 429 || status == 500 || status == 502 || status == 503 || status == 504;
    }

    /**
     * Hur länge vi väntar före nästa försök. Säger Voyage hur länge (Retry-After i sekunder)
     * används det, annars 2, 4, 8 ... sekunder. Aldrig längre än taket.
     */
    static long retryDelayMs(int attempt, String retryAfter, long maxDelayMs) {
        long delay = 1000L << Math.min(attempt, 10); // 2 s, 4 s, 8 s ...
        if (retryAfter != null) {
            try {
                delay = Math.max(0, Long.parseLong(retryAfter.strip())) * 1000;
            } catch (NumberFormatException ignored) {
                // Retry-After kan också vara ett datum; då används standardväntan
            }
        }
        return Math.min(delay, maxDelayMs);
    }

    /**
     * Läser vektorerna ur svaret. Voyage skickar dem i "data", var och en med sitt "index",
     * så de sorteras efter index i stället för att lita på ordningen.
     */
    static List<List<Double>> parseEmbeddings(ObjectMapper mapper, String json, int expected) {
        JsonNode data;
        try {
            data = mapper.readTree(json).path("data");
        } catch (JacksonException e) {
            throw new EmbeddingException("Voyage AI svarade med ogiltig JSON", e);
        }
        if (data.size() != expected) {
            throw new EmbeddingException("Voyage AI gav " + data.size() + " vektorer, väntade " + expected);
        }

        @SuppressWarnings("unchecked")
        List<Double>[] vectors = new List[expected];
        for (int i = 0; i < data.size(); i++) {
            JsonNode item = data.get(i);
            int index = item.path("index").asInt(i);
            List<Double> vector = mapper.convertValue(item.path("embedding"), new TypeReference<List<Double>>() {});
            if (index < 0 || index >= expected || vector == null || vector.size() != DIMENSIONS) {
                throw new EmbeddingException("Voyage AI gav en vektor med fel index eller storlek");
            }
            vectors[index] = vector;
        }
        return Arrays.asList(vectors);
    }

    private static String shorten(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 200 ? text : text.substring(0, 200) + "...";
    }
}
