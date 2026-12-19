package se.elitrobban.dokumentlasaren.service;

import com.mongodb.MongoException;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Projections;
import com.mongodb.client.model.Sorts;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import redis.clients.jedis.RedisClient;
import redis.clients.jedis.params.ScanParams;
import redis.clients.jedis.resps.ScanResult;
import se.elitrobban.dokumentlasaren.config.MongoConfig;
import se.elitrobban.dokumentlasaren.model.Hit;
import se.elitrobban.dokumentlasaren.model.SearchResponse;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sökningarna och Redis-delen från grupparbetets CliApp: fulltext (val 2), vektor (val 3),
 * historik (val 4), statistik (val 6) och cachen. Skillnaden är att svaren returneras som
 * data i stället för att skrivas ut, och att historiken gäller en besökare i taget.
 */
@Service
public class SearchService {

    static final int MAX_HITS = 5;
    static final int SNIPPET_LENGTH = 150;
    static final int TEXT_LENGTH = 2500;           // Så mycket av texten sidan och AI-svaret får se
    static final int CACHE_SECONDS = 600;          // 10 minuter, som i grupparbetet
    static final int HISTORY_SIZE = 10;
    static final int HISTORY_SECONDS = 7 * 24 * 3600; // En besökares historik sparas en vecka

    private final MongoDatabase database;
    private final RedisClient redis;
    private final EmbeddingService embeddingService;
    private final String prefix;
    private final int rateLimitPerHour;
    private final ObjectMapper mapper = new ObjectMapper();

    public SearchService(MongoDatabase database, RedisClient redis, EmbeddingService embeddingService,
                         @Value("${redis.prefix}") String prefix,
                         @Value("${search.rate-limit-per-hour}") int rateLimitPerHour) {
        this.database = database;
        this.redis = redis;
        this.embeddingService = embeddingService;
        this.prefix = prefix;
        this.rateLimitPerHour = rateLimitPerHour;
    }

    /** Räknar en fråga från en besökare (val 6). En gång per fråga, fast den söks på två sätt. */
    public void countSearch() {
        redis.incr(prefix + "stats:searches");
    }

    /**
     * Taket på antal frågor per IP-adress och timme. Räknaren ligger i Redis och
     * försvinner av sig själv när timmen är slut.
     */
    public boolean allowSearch(String ip) {
        return allow(ip);
    }

    /** Samma tak för AI-svaren, men en egen räknare: en fråga är både en sökning och ett svar. */
    public boolean allowAnswer(String ip) {
        return allow("svar:" + ip);
    }

    private boolean allow(String who) {
        String key = prefix + "ratelimit:" + who + ":" + (System.currentTimeMillis() / 3_600_000);
        long count = redis.incr(key);
        if (count == 1) {
            redis.expire(key, 3600);
        }
        return count <= rateLimitPerHour;
    }

    /** Fulltextsökning med text-indexet. Bästa träffen först, efter textScore. */
    public SearchResponse fullText(String query) {
        return cached("text", query, () -> {
            List<Hit> hits = new ArrayList<>();
            for (Document doc : database.getCollection(MongoConfig.DOCUMENTS).find(Filters.text(query))
                    .projection(Projections.fields(
                            Projections.include("fileName", "content"),
                            Projections.metaTextScore("score")))
                    .sort(Sorts.metaTextScore("score"))
                    .limit(MAX_HITS)) {
                hits.add(new Hit(hits.size() + 1, doc.getString("fileName"), null,
                        doc.getDouble("score"), snippet(doc.getString("content")), excerpt(doc.getString("content"))));
            }
            return hits;
        });
    }

    /**
     * Vektorsökning: frågan blir en vektor hos Voyage AI, och $vectorSearch hittar de bitar
     * vars vektorer ligger närmast. Filnamnet hämtas från documents med $lookup.
     */
    public SearchResponse vector(String query) {
        return cached("vektor", query, () -> {
            List<Double> queryVector = embeddingService.embedQuery(query);
            List<Document> pipeline = List.of(
                    new Document("$vectorSearch", new Document("index", MongoConfig.VECTOR_INDEX)
                            .append("path", "embedding")
                            .append("queryVector", queryVector)
                            .append("numCandidates", 100)
                            .append("limit", MAX_HITS)),
                    new Document("$lookup", new Document("from", MongoConfig.DOCUMENTS)
                            .append("localField", "documentId")
                            .append("foreignField", "_id")
                            .append("as", "doc")),
                    new Document("$project", new Document("_id", 0)
                            .append("chunkIndex", 1)
                            .append("text", 1)
                            .append("file", new Document("$first", "$doc.fileName"))
                            .append("score", new Document("$meta", "vectorSearchScore"))));

            List<Hit> hits = new ArrayList<>();
            for (Document hit : database.getCollection(MongoConfig.CHUNKS).aggregate(pipeline)) {
                hits.add(new Hit(hits.size() + 1, hit.getString("file"), hit.getInteger("chunkIndex", 0),
                        hit.getDouble("score"), snippet(hit.getString("text")), excerpt(hit.getString("text"))));
            }
            return hits;
        });
    }

    /**
     * Träffarna till AI-svaret. Sidan har nyss sökt på samma fråga, så de ligger oftast i Redis.
     * En sådan läsning räknas inte i statistiken, som gäller besökarnas sökningar.
     */
    List<Hit> hits(String type, String query) {
        String json = redis.get(cacheKey(type, query));
        if (json != null) {
            try {
                List<Hit> hits = mapper.readValue(json, new TypeReference<List<Hit>>() {});
                if (hits.stream().allMatch(h -> h.text() != null)) {
                    return hits;
                }
            } catch (JacksonException e) {
                // Trasigt värde: sök på nytt, precis som för ett gammalt värde utan text
            }
            redis.del(cacheKey(type, query));
        }
        return (type.equals("text") ? fullText(query) : vector(query)).hits();
    }

    private String cacheKey(String type, String query) {
        return prefix + "cache:" + type + ":" + query.toLowerCase();
    }

    private interface Search {
        List<Hit> run();
    }

    /**
     * Cachen från grupparbetet (printFromCache och printAndCache): finns svaret i Redis är det
     * en HIT, annars körs sökningen och svaret sparas i 10 minuter. Ett fel sparas aldrig.
     */
    private SearchResponse cached(String type, String query, Search search) {
        String key = cacheKey(type, query);

        String json = redis.get(key);
        if (json != null) {
            try {
                List<Hit> hits = mapper.readValue(json, new TypeReference<List<Hit>>() {});
                redis.incr(prefix + "stats:cache:hit");
                return new SearchResponse(type, query, hits, "HIT", redis.ttl(key), null);
            } catch (JacksonException e) {
                redis.del(key); // Trasigt värde: sök på nytt i stället
            }
        }

        redis.incr(prefix + "stats:cache:miss");
        List<Hit> hits;
        try {
            hits = search.run();
        } catch (EmbeddingException e) {
            return SearchResponse.failed(type, query, "Kunde inte nå Voyage AI: " + e.getMessage());
        } catch (MongoException e) {
            return SearchResponse.failed(type, query, "Kunde inte söka i Atlas: " + e.getMessage());
        }
        redis.setex(key, CACHE_SECONDS, mapper.writeValueAsString(hits));
        return new SearchResponse(type, query, hits, "MISS", null, null);
    }

    /** Tar bort alla sparade sökresultat. Körs efter en import, eftersom svaren kan ha ändrats. */
    public void clearCache() {
        ScanParams params = new ScanParams().match(prefix + "cache:*").count(200);
        String cursor = ScanParams.SCAN_POINTER_START;
        do {
            ScanResult<String> page = redis.scan(cursor, params);
            if (!page.getResult().isEmpty()) {
                redis.del(page.getResult().toArray(new String[0]));
            }
            cursor = page.getCursor();
        } while (!ScanParams.SCAN_POINTER_START.equals(cursor));
    }

    /** Sparar frågan i besökarens historik (val 4), högst de 10 senaste. */
    public void saveHistory(String visitorId, String query) {
        String key = historyKey(visitorId);
        redis.lpush(key, query);
        redis.ltrim(key, 0, HISTORY_SIZE - 1);
        redis.expire(key, HISTORY_SECONDS);
    }

    public List<String> history(String visitorId) {
        return redis.lrange(historyKey(visitorId), 0, HISTORY_SIZE - 1);
    }

    private String historyKey(String visitorId) {
        return prefix + "history:" + visitorId;
    }

    /** Statistiken (val 6): frågor, HIT och MISS, plus hur mycket som finns att söka i. */
    public Map<String, Object> stats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("searches", counter("stats:searches"));
        stats.put("cacheHit", counter("stats:cache:hit"));
        stats.put("cacheMiss", counter("stats:cache:miss"));
        stats.put("documents", database.getCollection(MongoConfig.DOCUMENTS).countDocuments());
        stats.put("chunks", database.getCollection(MongoConfig.CHUNKS).countDocuments());
        return stats;
    }

    private long counter(String name) {
        String value = redis.get(prefix + name);
        return value == null ? 0 : Long.parseLong(value);
    }

    /** Filerna som går att söka i, i bokstavsordning. */
    public List<Map<String, Object>> documents() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Document doc : database.getCollection(MongoConfig.DOCUMENTS).find()
                .projection(Projections.include("fileName", "content", "importedAt"))
                .sort(Sorts.ascending("fileName"))) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("fileName", doc.getString("fileName"));
            item.put("characters", doc.getString("content").length());
            item.put("importedAt", doc.getDate("importedAt"));
            list.add(item);
        }
        return list;
    }

    /** Sant om både Atlas och Redis svarar. Används av Render för att se att appen lever. */
    public boolean healthy() {
        try {
            database.runCommand(new Document("ping", 1));
            return "PONG".equalsIgnoreCase(redis.ping());
        } catch (RuntimeException e) {
            return false;
        }
    }

    // Texten med sina radbrytningar, avkortad om dokumentet är långt
    static String excerpt(String content) {
        String text = content == null ? "" : content.strip();
        return text.length() <= TEXT_LENGTH ? text : text.substring(0, TEXT_LENGTH) + "...";
    }

    // Början av texten på en rad, högst SNIPPET_LENGTH tecken (samma som i CliApp)
    static String snippet(String content) {
        if (content == null) {
            return "";
        }
        String oneLine = content.strip().replaceAll("\\s+", " ");
        if (oneLine.length() <= SNIPPET_LENGTH) {
            return oneLine;
        }
        return oneLine.substring(0, SNIPPET_LENGTH) + "...";
    }
}
