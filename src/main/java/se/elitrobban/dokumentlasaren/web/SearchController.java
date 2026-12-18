package se.elitrobban.dokumentlasaren.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import se.elitrobban.dokumentlasaren.config.ClientIp;
import se.elitrobban.dokumentlasaren.service.SearchService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Det besökarna når: sökningen, historiken, statistiken och listan över filer.
 * Motsvarar enkelt läge i grupparbetets CliApp, där en fråga kör både fulltext och vektor.
 */
@RestController
@RequestMapping("/api")
public class SearchController {

    static final int MAX_QUERY_LENGTH = 200;
    // Webbsidan skickar ett slumpat id per webbläsare, så att historiken blir besökarens egen.
    private static final Pattern VISITOR_ID = Pattern.compile("[A-Za-z0-9-]{8,64}");

    private final SearchService searchService;

    public SearchController(SearchService searchService) {
        this.searchService = searchService;
    }

    /**
     * Söker med frågan q. type är "text", "vektor" eller "alla" (båda, som enkelt läge).
     */
    @GetMapping("/search")
    public ResponseEntity<Map<String, Object>> search(
            @RequestParam("q") String q,
            @RequestParam(value = "type", defaultValue = "alla") String type,
            @RequestHeader(value = "X-Visitor-Id", required = false) String visitorId,
            HttpServletRequest request) {

        String query = q.strip();
        if (query.isEmpty()) {
            return error(HttpStatus.BAD_REQUEST, "Skriv en fråga.");
        }
        if (query.length() > MAX_QUERY_LENGTH) {
            return error(HttpStatus.BAD_REQUEST, "Frågan får vara högst " + MAX_QUERY_LENGTH + " tecken.");
        }
        boolean text = type.equals("text") || type.equals("alla");
        boolean vector = type.equals("vektor") || type.equals("alla");
        if (!text && !vector) {
            return error(HttpStatus.BAD_REQUEST, "type ska vara text, vektor eller alla.");
        }
        if (!searchService.allowSearch(ClientIp.of(request))) {
            return error(HttpStatus.TOO_MANY_REQUESTS, "För många sökningar. Försök igen om en stund.");
        }

        searchService.countSearch();
        if (isValidVisitor(visitorId)) {
            searchService.saveHistory(visitorId, query);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        if (text) {
            body.put("text", searchService.fullText(query));
        }
        if (vector) {
            body.put("vektor", searchService.vector(query));
        }
        return ResponseEntity.ok(body);
    }

    /** Besökarens egna senaste frågor, nyast först. */
    @GetMapping("/history")
    public List<String> history(@RequestHeader(value = "X-Visitor-Id", required = false) String visitorId) {
        return isValidVisitor(visitorId) ? searchService.history(visitorId) : List.of();
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return searchService.stats();
    }

    @GetMapping("/documents")
    public List<Map<String, Object>> documents() {
        return searchService.documents();
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return searchService.healthy()
                ? ResponseEntity.ok(Map.of("status", "ok"))
                : ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("status", "Atlas eller Redis svarar inte"));
    }

    static boolean isValidVisitor(String visitorId) {
        return visitorId != null && VISITOR_ID.matcher(visitorId).matches();
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
