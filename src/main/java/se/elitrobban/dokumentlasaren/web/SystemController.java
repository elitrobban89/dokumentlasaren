package se.elitrobban.dokumentlasaren.web;

import com.mongodb.client.MongoDatabase;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringBootVersion;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import redis.clients.jedis.RedisClient;
import se.elitrobban.dokumentlasaren.service.EmbeddingService;
import se.elitrobban.dokumentlasaren.service.GroqService;
import se.elitrobban.dokumentlasaren.service.SearchService;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Vad som kör just nu, för uppstartsskärmen (static/splash.js) och splashvakten i CarAdvice.
 * Versionerna läses ur JVM:en, Spring, Atlas och Redis, så de kan inte bli gamla.
 */
@RestController
public class SystemController {

    private final MongoDatabase database;
    private final RedisClient redis;
    private final SearchService searchService;
    private final GroqService groq;
    private final String model;

    public SystemController(MongoDatabase database, RedisClient redis, SearchService searchService,
                            GroqService groq, @Value("${voyage.model}") String model) {
        this.database = database;
        this.redis = redis;
        this.searchService = searchService;
        this.groq = groq;
        this.model = model;
    }

    @GetMapping("/api/system")
    public ResponseEntity<Map<String, Object>> system() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("java", System.getProperty("java.version"));
        body.put("springBoot", SpringBootVersion.getVersion());
        body.put("db", orNull(() -> "MongoDB " + database.runCommand(new Document("buildInfo", 1)).getString("version")));
        body.put("cache", orNull(() -> cacheVersion(redis.info("server"))));
        body.put("modell", model);
        body.put("dimensioner", EmbeddingService.DIMENSIONS);
        body.put("svarsmodell", groq.model());
        Map<String, Object> stats = orNull(searchService::stats);
        if (stats != null) {
            body.put("dokument", stats.get("documents"));
            body.put("bitar", stats.get("chunks"));
        }
        body.put("deployCommit", shortCommit(System.getenv("RENDER_GIT_COMMIT")));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    /** Renders Key Value är Valkey, som svarar med båda versionerna. Då visas det som faktiskt kör. */
    static String cacheVersion(String info) {
        for (String name : new String[] {"valkey", "redis"}) {
            Matcher m = Pattern.compile("^" + name + "_version:([\\w.]+)", Pattern.MULTILINE).matcher(info == null ? "" : info);
            if (m.find()) {
                return (name.equals("valkey") ? "Valkey " : "Redis ") + m.group(1);
            }
        }
        return null;
    }

    static String shortCommit(String commit) {
        return commit == null || commit.isBlank() ? null : commit.substring(0, Math.min(7, commit.length()));
    }

    // Svarar en källa inte visas raden utan version. Skärmen ska aldrig stoppa sidan.
    private static <T> T orNull(Supplier<T> source) {
        try {
            return source.get();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
