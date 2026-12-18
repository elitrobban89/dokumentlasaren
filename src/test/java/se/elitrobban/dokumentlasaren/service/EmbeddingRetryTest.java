package se.elitrobban.dokumentlasaren.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

// Omförsöken mot en liten lokal server som låtsas vara Voyage AI
class EmbeddingRetryTest {

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();
    private final List<Long> waits = new ArrayList<>();

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static String okBody() {
        String vector = "[" + String.join(",", Collections.nCopies(EmbeddingService.DIMENSIONS, "0.5")) + "]";
        return "{\"data\":[{\"embedding\":" + vector + ",\"index\":0}]}";
    }

    // Servern svarar med statuskoderna i tur och ordning; därefter 200 med en vektor
    private EmbeddingService serviceAnswering(int... statuses) throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/v1/embeddings", exchange -> {
            int call = calls.getAndIncrement();
            int status = call < statuses.length ? statuses[call] : 200;
            byte[] body = (status == 200 ? okBody() : "{\"detail\":\"för många anrop\"}")
                    .getBytes(StandardCharsets.UTF_8);
            if (status == 429) {
                exchange.getResponseHeaders().add("Retry-After", "1");
            }
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        URI url = URI.create("http://localhost:" + server.getAddress().getPort() + "/v1/embeddings");
        return new EmbeddingService("testnyckel", "voyage-4", url, waits::add);
    }

    @Test
    void importenForsokerIgenVid429() throws IOException {
        EmbeddingService service = serviceAnswering(429, 429);

        List<List<Double>> vectors = service.embedDocuments(List.of("Volvo 240"));

        assertEquals(1, vectors.size());
        assertEquals(3, calls.get());
        assertEquals(List.of(1000L, 1000L), waits); // Retry-After: 1 sekund
    }

    @Test
    void importenGerUppEfterFyraForsok() throws IOException {
        EmbeddingService service = serviceAnswering(429, 429, 429, 429);

        EmbeddingException e = assertThrows(EmbeddingException.class,
                () -> service.embedDocuments(List.of("Volvo 240")));

        assertEquals(4, calls.get());
        assertTrue(e.getMessage().contains("429"));
        assertTrue(e.getMessage().contains("efter 4 försök"));
    }

    @Test
    void sokningenForsokerBaraEnGangTill() throws IOException {
        EmbeddingService service = serviceAnswering(503, 503);

        assertThrows(EmbeddingException.class, () -> service.embedQuery("familjebil"));
        assertEquals(2, calls.get());
    }

    @Test
    void felNyckelForsoksInteIgen() throws IOException {
        EmbeddingService service = serviceAnswering(401);

        assertThrows(EmbeddingException.class, () -> service.embedQuery("familjebil"));
        assertEquals(1, calls.get());
        assertTrue(waits.isEmpty());
    }

    @Test
    void vantetiden() {
        assertEquals(2_000, EmbeddingService.retryDelayMs(1, null, 20_000));
        assertEquals(8_000, EmbeddingService.retryDelayMs(3, null, 20_000));
        assertEquals(20_000, EmbeddingService.retryDelayMs(6, null, 20_000));  // taket
        assertEquals(5_000, EmbeddingService.retryDelayMs(1, "5", 20_000));    // Retry-After
        assertEquals(3_000, EmbeddingService.retryDelayMs(1, "60", 3_000));    // Retry-After över taket
        assertEquals(2_000, EmbeddingService.retryDelayMs(1, "Wed, 21 Oct 2026 07:28:00 GMT", 20_000));
    }
}
