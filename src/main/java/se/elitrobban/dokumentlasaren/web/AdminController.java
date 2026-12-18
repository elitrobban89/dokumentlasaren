package se.elitrobban.dokumentlasaren.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import se.elitrobban.dokumentlasaren.model.ImportResult;
import se.elitrobban.dokumentlasaren.model.ImportResult.Status;
import se.elitrobban.dokumentlasaren.service.DocumentImporter;
import se.elitrobban.dokumentlasaren.service.SearchService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Uppladdningen. Bara den som har ADMIN_KEY får ladda upp, besökarna kan bara söka. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    static final int MAX_FILES = 20;

    private final DocumentImporter importer;
    private final SearchService searchService;
    private final String adminKey;

    public AdminController(DocumentImporter importer, SearchService searchService,
                           @Value("${admin.key}") String adminKey) {
        this.importer = importer;
        this.searchService = searchService;
        this.adminKey = adminKey;
    }

    @PostMapping("/import")
    public ResponseEntity<?> importFiles(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                         @RequestParam("files") List<MultipartFile> files) {
        if (!keyMatches(adminKey, key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Fel adminnyckel."));
        }
        if (files.size() > MAX_FILES) {
            return ResponseEntity.badRequest().body(Map.of("error", "Högst " + MAX_FILES + " filer åt gången."));
        }

        List<ImportResult> results = new ArrayList<>();
        for (MultipartFile file : files) {
            try {
                results.add(importer.importFile(file.getOriginalFilename(), file.getBytes()));
            } catch (IOException e) {
                results.add(ImportResult.of(file.getOriginalFilename(), Status.FEL,
                        "Kunde inte ta emot filen: " + e.getMessage()));
            }
        }

        // Ny data kan ge andra svar, så gamla sökresultat tas bort (som clearCache i CliApp)
        if (results.stream().anyMatch(ImportResult::changedData)) {
            searchService.clearCache();
        }
        return ResponseEntity.ok(results);
    }

    /**
     * Jämför nycklarna i konstant tid, som i CarAdvice: String.equals avbryter vid första
     * olika tecken, så svarstiden kunde avslöja hur mycket av en gissning som stämde.
     * Saknas ADMIN_KEY är uppladdningen avstängd.
     */
    static boolean keyMatches(String expected, String given) {
        if (expected == null || expected.isBlank() || given == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                given.getBytes(StandardCharsets.UTF_8));
    }
}
