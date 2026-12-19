package se.elitrobban.dokumentlasaren.service;

import org.junit.jupiter.api.Test;
import se.elitrobban.dokumentlasaren.model.AnswerResponse.Source;
import se.elitrobban.dokumentlasaren.model.Hit;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AnswerServiceTest {

    private static Hit hit(String file, String text) {
        return new Hit(1, file, 0, 0.7, text, text);
    }

    private final List<Hit> vector = List.of(hit("v70.md", "Kombi"), hit("niro.md", "Crossover"), hit("v70.md", "Familjebil"));

    @Test
    void varjeFilFarEttNummer() {
        assertEquals(List.of(new Source(1, "v70.md"), new Source(2, "niro.md")), AnswerService.sources(vector));
    }

    @Test
    void fulltextenFyllerPaMedDokumentSomVektorsokningenMissade() {
        List<Hit> text = List.of(hit("niro.md", "x"), hit("240.pdf", "x"), hit("golf.md", "x"), hit("saab.md", "x"));

        List<Hit> passages = AnswerService.passages(vector, text);

        assertEquals(List.of("v70.md", "niro.md", "v70.md", "240.pdf", "golf.md"),
                passages.stream().map(Hit::file).toList());
    }

    @Test
    void utanVektortraffarAnvandsHelaFulltexten() {
        List<Hit> text = List.of(hit("a.md", "x"), hit("b.md", "x"), hit("c.md", "x"));
        assertEquals(text, AnswerService.passages(List.of(), text));
    }

    @Test
    void promptenSamlarBitarnaPerKallaOchSlutarMedFragan() {
        String prompt = AnswerService.userPrompt("vilken bil?", vector, AnswerService.sources(vector));

        assertTrue(prompt.contains("[1] v70.md\nKombi\n\nFamiljebil\n\n[2] niro.md\nCrossover"));
        assertTrue(prompt.endsWith("Fråga: vilken bil?"));
    }
}
