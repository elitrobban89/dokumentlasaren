package se.elitrobban.dokumentlasaren.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import se.elitrobban.dokumentlasaren.config.ClientIp;
import se.elitrobban.dokumentlasaren.model.AnswerResponse;
import se.elitrobban.dokumentlasaren.service.AnswerService;
import se.elitrobban.dokumentlasaren.service.SearchService;

/** AI-svaret. Ett eget anrop, så att sökresultaten visas direkt och svaret fylls på när det är klart. */
@RestController
public class AnswerController {

    private final AnswerService answerService;
    private final SearchService searchService;

    public AnswerController(AnswerService answerService, SearchService searchService) {
        this.answerService = answerService;
        this.searchService = searchService;
    }

    @GetMapping("/api/answer")
    public ResponseEntity<AnswerResponse> answer(@RequestParam("q") String q, HttpServletRequest request) {
        String query = q.strip();
        if (query.isEmpty() || query.length() > SearchController.MAX_QUERY_LENGTH) {
            return ResponseEntity.badRequest().body(AnswerResponse.failed(
                    "Frågan får vara 1 till " + SearchController.MAX_QUERY_LENGTH + " tecken."));
        }
        if (!answerService.enabled()) {
            return ResponseEntity.ok(AnswerResponse.unavailable());
        }
        if (!searchService.allowAnswer(ClientIp.of(request))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(AnswerResponse.failed("För många frågor. Försök igen om en stund."));
        }
        return ResponseEntity.ok(answerService.answer(query));
    }
}
