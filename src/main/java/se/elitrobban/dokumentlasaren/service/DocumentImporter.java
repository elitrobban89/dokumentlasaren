package se.elitrobban.dokumentlasaren.service;

import com.mongodb.MongoException;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;
import se.elitrobban.dokumentlasaren.config.MongoConfig;
import se.elitrobban.dokumentlasaren.model.ImportResult;
import se.elitrobban.dokumentlasaren.model.ImportResult.Status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;

/**
 * Importen från grupparbetet (Stefans DocumentImporter), men för uppladdade filer i stället
 * för sökvägar på den egna datorn. Samma regler: SHA-256 på innehållet, inga dubbletter,
 * ett ändrat innehåll ersätter det gamla, och vektorerna räknas ut innan något sparas.
 */
@Service
public class DocumentImporter {

    private static final int MAX_FILE_NAME = 200;

    private final MongoDatabase database;
    private final EmbeddingService embeddingService;
    private final Chunker chunker = new Chunker();

    public DocumentImporter(MongoDatabase database, EmbeddingService embeddingService) {
        this.database = database;
        this.embeddingService = embeddingService;
    }

    public ImportResult importFile(String originalName, byte[] bytes) {
        String fileName = cleanFileName(originalName);
        if (!isSupported(fileName)) {
            return ImportResult.of(fileName, Status.STODS_INTE, "Bara .txt, .md och .pdf stöds.");
        }

        String content;
        try {
            content = readText(fileName, bytes);
        } catch (IOException e) {
            return ImportResult.of(fileName, Status.FEL, "Kunde inte läsa filen: " + e.getMessage());
        }
        if (content.isBlank()) {
            return ImportResult.of(fileName, Status.TOM, "Filen innehåller ingen text.");
        }

        try {
            return save(fileName, content);
        } catch (EmbeddingException e) {
            return ImportResult.of(fileName, Status.FEL, "Kunde inte skapa vektorer: " + e.getMessage());
        } catch (MongoException e) {
            return ImportResult.of(fileName, Status.FEL, "Kunde inte spara i Atlas: " + e.getMessage());
        }
    }

    private ImportResult save(String fileName, String content) {
        String hash = sha256(content);
        MongoCollection<Document> documents = database.getCollection(MongoConfig.DOCUMENTS);
        MongoCollection<Document> chunks = database.getCollection(MongoConfig.CHUNKS);

        Document existing = documents.find(Filters.eq("fileName", fileName)).first();
        if (existing != null) {
            if (hash.equals(existing.getString("sha256"))) {
                return ImportResult.of(fileName, Status.OFORANDRAD, "Filen finns redan och är oförändrad.");
            }
            ObjectId id = existing.getObjectId("_id");
            // Vektorerna först: svarar inte Voyage AI ändras ingenting i Atlas.
            List<Document> chunkDocuments = createChunks(id, content);
            chunks.deleteMany(Filters.eq("documentId", id));
            documents.updateOne(Filters.eq("_id", id), Updates.combine(
                    Updates.set("content", content),
                    Updates.set("sha256", hash),
                    Updates.set("importedAt", new Date())));
            chunks.insertMany(chunkDocuments);
            return new ImportResult(fileName, Status.UPPDATERAD, chunkDocuments.size(), "Nytt innehåll har sparats.");
        }

        Document duplicate = documents.find(Filters.eq("sha256", hash)).first();
        if (duplicate != null) {
            return ImportResult.of(fileName, Status.DUBBLETT,
                    "Samma innehåll finns redan som " + duplicate.getString("fileName") + ".");
        }

        ObjectId id = new ObjectId();
        List<Document> chunkDocuments = createChunks(id, content);
        documents.insertOne(new Document("_id", id)
                .append("fileName", fileName)
                .append("content", content)
                .append("sha256", hash)
                .append("importedAt", new Date()));
        chunks.insertMany(chunkDocuments);
        return new ImportResult(fileName, Status.SPARAD, chunkDocuments.size(), "Filen har sparats.");
    }

    // En bit per chunk, med en vektor var. Alla bitar skickas till Voyage AI i samma anrop.
    private List<Document> createChunks(ObjectId documentId, String content) {
        List<String> texts = chunker.chunkText(content);
        List<List<Double>> vectors = embeddingService.embedDocuments(texts);

        List<Document> chunkDocuments = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            chunkDocuments.add(new Document("documentId", documentId)
                    .append("chunkIndex", i)
                    .append("text", texts.get(i))
                    .append("embedding", vectors.get(i)));
        }
        return chunkDocuments;
    }

    /**
     * Läser texten i en uppladdad fil: .pdf med PDFBox, allt annat som UTF-8.
     * En PDF med bara bilder ger ingen text och räknas som tom.
     */
    static String readText(String fileName, byte[] bytes) throws IOException {
        if (fileName.toLowerCase().endsWith(".pdf")) {
            try (PDDocument pdf = Loader.loadPDF(bytes)) {
                return new PDFTextStripper().getText(pdf);
            }
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        return text.startsWith("\uFEFF") ? text.substring(1) : text; // BOM från t.ex. Anteckningar
    }

    static boolean isSupported(String fileName) {
        String name = fileName.toLowerCase();
        return name.endsWith(".txt") || name.endsWith(".md") || name.endsWith(".pdf");
    }

    /** Bara själva filnamnet: vissa webbläsare skickar med hela sökvägen. */
    static String cleanFileName(String originalName) {
        if (originalName == null || originalName.isBlank()) {
            return "namnlös.txt";
        }
        String name = originalName.strip();
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        return name.length() <= MAX_FILE_NAME ? name : name.substring(name.length() - MAX_FILE_NAME);
    }

    static String sha256(String content) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 finns inte", e); // Finns i alla Java-versioner
        }
    }
}
