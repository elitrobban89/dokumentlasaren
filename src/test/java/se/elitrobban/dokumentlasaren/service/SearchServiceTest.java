package se.elitrobban.dokumentlasaren.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SearchServiceTest {

    @Test
    void utdragetBlirEnRad() {
        assertEquals("a b", SearchService.snippet("  a\n\n b  "));
        assertEquals("", SearchService.snippet(null));
    }

    @Test
    void utdragetArHogst150Tecken() {
        assertEquals(153, SearchService.snippet("x".repeat(400)).length()); // 150 tecken + "..."
    }
}
