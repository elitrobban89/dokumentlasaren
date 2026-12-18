package se.elitrobban.dokumentlasaren.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChunkerTest {

    private final Chunker chunker = new Chunker();

    // En liten Chunker (högst 100 tecken, 20 tecken överlapp) så att korta testtexter delas i flera chunks
    private final Chunker small = new Chunker(100, 20);

    // Bygger en text med n numrerade meningar: "Mening 1. Mening 2. ..."
    private static String sentences(int n) {
        List<String> list = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            list.add("Mening " + i + ".");
        }
        return String.join(" ", list);
    }

    private static List<String> sentencesIn(String chunk) {
        return List.of(chunk.split("(?<=[.!?])\\s+"));
    }

    @Test
    void nullGerTomLista() {
        assertTrue(chunker.chunkText(null).isEmpty());
    }

    @Test
    void tomTextGerTomLista() {
        assertTrue(chunker.chunkText("").isEmpty());
        assertTrue(chunker.chunkText("   \n  ").isEmpty());
    }

    @Test
    void enMeningGerEnChunk() {
        List<String> chunks = chunker.chunkText("Volvo XC60 är en SUV.");

        assertEquals(List.of("Volvo XC60 är en SUV."), chunks);
    }

    @Test
    void kortTextRymsIEnChunk() {
        // 10 meningar är ungefär 100 tecken, långt under standardgränsen 1400
        List<String> chunks = chunker.chunkText(sentences(10));

        assertEquals(1, chunks.size());
        assertEquals(sentences(10), chunks.getFirst());
    }

    @Test
    void textOverGransenGerFleraChunks() {
        List<String> chunks = small.chunkText(sentences(20));

        assertTrue(chunks.size() > 1, "Väntade flera chunks, fick " + chunks.size());
    }

    @Test
    void ingenChunkArLangreAnGransen() {
        List<String> chunks = small.chunkText(sentences(47));

        for (String chunk : chunks) {
            assertTrue(chunk.length() <= 100, "För lång chunk (" + chunk.length() + " tecken): " + chunk);
        }
    }

    @Test
    void nastaChunkBorjarMedSlutetAvForegaende() {
        List<String> chunks = small.chunkText(sentences(47));

        for (int i = 0; i < chunks.size() - 1; i++) {
            List<String> current = sentencesIn(chunks.get(i));
            List<String> next = sentencesIn(chunks.get(i + 1));
            int start = current.indexOf(next.getFirst());
            assertTrue(start > 0, "Chunk " + (i + 1) + " ska börja med en mening från slutet av chunk " + i);

            // Överlappet är meningarna från start till slutet av chunken, och får vara högst 20 tecken
            String overlap = String.join("", current.subList(start, current.size()));
            assertTrue(overlap.length() <= 20, "För stort överlapp: " + overlap);
        }
    }

    @Test
    void ingenMeningForsvinner() {
        List<String> chunks = small.chunkText(sentences(47));
        String allText = String.join(" ", chunks);

        for (int i = 1; i <= 47; i++) {
            assertTrue(allText.contains("Mening " + i + "."), "Mening " + i + " saknas");
        }
    }

    @Test
    void ingenChunkBestarBaraAvOverlapp() {
        List<String> chunks = small.chunkText(sentences(47));

        for (int i = 0; i < chunks.size() - 1; i++) {
            List<String> current = sentencesIn(chunks.get(i));
            List<String> next = sentencesIn(chunks.get(i + 1));
            assertFalse(current.contains(next.getLast()),
                    "Chunk " + (i + 1) + " innehåller inget nytt");
        }
    }

    @Test
    void langMeningDelasInte() {
        // En mening längre än gränsen hamnar hel i en egen chunk
        String longSentence = "Den här meningen är mycket längre än hundra tecken eftersom den beskriver "
                + "en bil med många detaljer om motor och växellåda.";

        List<String> chunks = small.chunkText("Kort mening. " + longSentence + " Sista meningen.");

        assertTrue(chunks.contains(longSentence));
    }

    @Test
    void ogiltigaVardenGerUndantag() {
        assertThrows(IllegalArgumentException.class, () -> new Chunker(0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Chunker(100, 100));
    }

    @Test
    void fragetecknOchUtropstecknAvslutarMeningar() {
        String text = "Är det en elbil? Ja! Den laddas hemma.";

        List<String> chunks = chunker.chunkText(text);

        assertEquals(1, chunks.size());
        assertEquals(3, sentencesIn(chunks.getFirst()).size());
    }
}
