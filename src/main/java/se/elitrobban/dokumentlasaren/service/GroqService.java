package se.elitrobban.dokumentlasaren.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Språkmodellen hos Groq, som skriver AI-svaret. Modellerna provas i tur och ordning: är den
 * första full (429), nere eller avvecklad får nästa försöka. Gränserna räknas per modell.
 */
@Service
public class GroqService {

    private static final String GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";
    // Hela gränsen räknas av i förväg på gratisnivån: gpt-oss har 8 000 tokens per minut totalt,
    // qwen bara 1 000 per minut i svaret och nekar allt som ber om mer.
    static final int MAX_TOKENS_GPT_OSS = 1200;
    static final int MAX_TOKENS_OTHERS = 600;
    /** Så länge får besökaren vänta på att minutgränsen släpper. Dygnsgränsen är aldrig så nära. */
    static final long MAX_WAIT_SECONDS = 10;

    /** Svaret och vilken modell som skrev det. */
    public record Completion(String text, String model) {}

    private final String apiKey;
    private final List<String> models;
    private final URI url;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper mapper = new ObjectMapper();

    @Autowired
    public GroqService(@Value("${groq.api.key}") String apiKey, @Value("${groq.models}") List<String> models) {
        this(apiKey, models, URI.create(GROQ_URL));
    }

    // För testerna: en egen adress
    GroqService(String apiKey, List<String> models, URI url) {
        this.apiKey = apiKey;
        this.models = models;
        this.url = url;
    }

    public boolean enabled() {
        return apiKey != null && !apiKey.isBlank();
    }

    /** Modellen som används i första hand, eller null om nyckeln saknas. */
    public String model() {
        return enabled() ? models.getFirst() : null;
    }

    public Completion complete(String system, String user) {
        if (!enabled()) {
            throw new GroqException("GROQ_API_KEY saknas.");
        }
        String lastError = "ingen modell är inställd";
        Long wait = null; // Sekunder tills första modellen har plats igen
        for (int i = 0; i <= models.size(); i++) {
            boolean secondTry = i == models.size();
            if (secondTry && wait == null) {
                break;
            }
            String model = models.get(secondTry ? 0 : i);
            try {
                if (secondTry) {
                    Thread.sleep(Duration.ofSeconds(wait));
                }
                HttpResponse<String> response = httpClient.send(request(model, system, user),
                        HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status == 401 || status == 403) {
                    throw new GroqException("Groq godkände inte nyckeln (felkod " + status + ")");
                }
                String text = status == 200 ? content(response.body()) : "";
                if (!text.isBlank()) {
                    return new Completion(text, model);
                }
                if (status == 429 && i == 0) {
                    wait = shortWait(response.headers().firstValue("Retry-After").orElse(null));
                }
                lastError = model + ": " + (status == 200 ? "tomt svar" : "felkod " + status);
            } catch (IOException e) {
                lastError = model + ": " + e.getClass().getSimpleName();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new GroqException("Avbruten medan Groq anropades");
            }
        }
        throw new GroqException("Inget svar från Groq (" + lastError + ")");
    }

    /** Väntan i sekunder om den är kort nog, annars null. Retry-After kan saknas eller vara ett datum. */
    static Long shortWait(String retryAfter) {
        try {
            long seconds = retryAfter == null ? -1 : Long.parseLong(retryAfter.strip());
            return seconds >= 0 && seconds <= MAX_WAIT_SECONDS ? seconds : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private HttpRequest request(String model, String system, String user) {
        boolean gptOss = model.startsWith("openai/");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", List.of(
                Map.of("role", "system", "content", system),
                Map.of("role", "user", "content", user)));
        body.put("temperature", 0.3);
        body.put("max_completion_tokens", gptOss ? MAX_TOKENS_GPT_OSS : MAX_TOKENS_OTHERS);
        // Resonemanget räknas mot max_completion_tokens. gpt-oss kan inte stänga av det, qwen kan.
        body.put("reasoning_effort", gptOss ? "low" : "none");
        if (gptOss) {
            body.put("include_reasoning", false);
        }
        return HttpRequest.newBuilder(url)
                .timeout(Duration.ofSeconds(25))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                .build();
    }

    private String content(String json) {
        try {
            JsonNode content = mapper.readTree(json).path("choices").path(0).path("message").path("content");
            return content.isString() ? content.asString().strip() : "";
        } catch (JacksonException e) {
            return "";
        }
    }
}
