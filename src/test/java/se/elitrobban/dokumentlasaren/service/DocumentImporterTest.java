package se.elitrobban.dokumentlasaren.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

// Testar läsningen av uppladdade filer. Själva importen kräver Atlas och Voyage AI och testas inte här.
class DocumentImporterTest {

    private static final Path PDF = Path.of("testdata", "bilar", "volvo-240.pdf");

    @Test
    void pdfGerTextenMedAaoo() throws IOException {
        String text = DocumentImporter.readText("volvo-240.pdf", Files.readAllBytes(PDF));
        assertTrue(text.contains("Volvo 240"));
        assertTrue(text.contains("Säkerhet"));
        assertTrue(text.contains("Göteborg"));
    }

    @Test
    void mdLasesSomUtf8() throws IOException {
        Path md = Path.of("testdata", "bilar", "saab-9-3.md");
        assertEquals(Files.readString(md), DocumentImporter.readText("saab-9-3.md", Files.readAllBytes(md)));
    }

    @Test
    void bomTasBort() throws IOException {
        byte[] bytes = "\uFEFFHej på dig".getBytes(StandardCharsets.UTF_8);
        assertEquals("Hej på dig", DocumentImporter.readText("a.txt", bytes));
    }

    @Test
    void pdfUtanTextRaknasSomTom() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            pdf.save(out);
        }
        assertTrue(DocumentImporter.readText("tom.pdf", out.toByteArray()).isBlank());
    }

    @Test
    void trasigPdfGerIOException() {
        byte[] bytes = "det här är ingen pdf".getBytes(StandardCharsets.UTF_8);
        assertThrows(IOException.class, () -> DocumentImporter.readText("trasig.pdf", bytes));
    }

    @Test
    void baraTxtMdOchPdfStods() {
        assertTrue(DocumentImporter.isSupported("a.TXT"));
        assertTrue(DocumentImporter.isSupported("a.md"));
        assertTrue(DocumentImporter.isSupported("a.pdf"));
        assertFalse(DocumentImporter.isSupported("bilregister.csv"));
        assertFalse(DocumentImporter.isSupported("bild.png"));
    }

    @Test
    void filnamnetUtanSokvag() {
        assertEquals("volvo.md", DocumentImporter.cleanFileName("C:\\Users\\robba\\volvo.md"));
        assertEquals("volvo.md", DocumentImporter.cleanFileName("mapp/undermapp/volvo.md"));
        assertEquals("namnlös.txt", DocumentImporter.cleanFileName(null));
        assertEquals(200, DocumentImporter.cleanFileName("a".repeat(300) + ".md").length());
    }

    @Test
    void sammaInnehallGerSammaHash() {
        assertEquals(DocumentImporter.sha256("Volvo"), DocumentImporter.sha256("Volvo"));
        assertNotEquals(DocumentImporter.sha256("Volvo"), DocumentImporter.sha256("volvo"));
        assertEquals(64, DocumentImporter.sha256("Volvo").length());
    }
}
