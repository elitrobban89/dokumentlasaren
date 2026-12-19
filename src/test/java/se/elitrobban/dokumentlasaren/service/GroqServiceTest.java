package se.elitrobban.dokumentlasaren.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

// Mot en liten lokal server som låtsas vara Groq
class GroqServiceTest {

    private record Answer(int status, String body, String retryAfter) {
        Answer(int status, String body) {
            this(status, body, null);
        }
    }

    private static final Answer OK = new Answer(200, "{\"choices\":[{\"message\":{\"content\":\" Volvo V70 [1] \"}}]}");
    private static final Answer EMPTY = new Answer(200, "{\"choices\":[{\"message\":{\"content\":\"\"}}]}");

    private HttpServer server;
    private final List<String> requests = new CopyOnWriteArrayList<>();

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    // Servern ger svaren i tur och ordning
    private GroqService serviceAnswering(Answer... answers) throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            Answer answer = answers[requests.size()];
            requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (answer.retryAfter() != null) {
                exchange.getResponseHeaders().add("Retry-After", answer.retryAfter());
            }
            byte[] body = answer.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(answer.status(), body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        return new GroqService("testnyckel", List.of("openai/gpt-oss-120b", "qwen/qwen3.8-27b"),
                URI.create("http://localhost:" + server.getAddress().getPort() + "/"));
    }

    @Test
    void forstaModellenSvarar() throws IOException {
        GroqService.Completion answer = serviceAnswering(OK).complete("system", "fråga");

        assertEquals("Volvo V70 [1]", answer.text());
        assertEquals("openai/gpt-oss-120b", answer.model());
        assertTrue(requests.getFirst().contains("\"reasoning_effort\":\"low\""));
    }

    @Test
    void narForstaModellenArFullSvararNasta() throws IOException {
        GroqService.Completion answer = serviceAnswering(new Answer(429, "{}"), OK).complete("system", "fråga");

        assertEquals("qwen/qwen3.8-27b", answer.model());
        assertTrue(requests.get(1).contains("\"reasoning_effort\":\"none\""));
        assertFalse(requests.get(1).contains("include_reasoning"));
    }

    @Test
    void narAllaArFullaProvasForstaModellenIgenEfterEnKortVantan() throws IOException {
        GroqService.Completion answer = serviceAnswering(new Answer(429, "{}", "0"), new Answer(429, "{}"), OK)
                .complete("system", "fråga");

        assertEquals("openai/gpt-oss-120b", answer.model());
        assertEquals(3, requests.size());
    }

    @Test
    void dygnsgransenVantasInteUt() {
        assertEquals(3L, GroqService.shortWait("3"));
        assertNull(GroqService.shortWait("3600"));
        assertNull(GroqService.shortWait(null));
        assertNull(GroqService.shortWait("Wed, 21 Oct 2026 07:28:00 GMT"));
    }

    @Test
    void tomtSvarRaknasSomFel() throws IOException {
        GroqService service = serviceAnswering(EMPTY, new Answer(503, "{}"));
        assertThrows(GroqException.class, () -> service.complete("system", "fråga"));
        assertEquals(2, requests.size());
    }

    @Test
    void felNyckelProvasInteIgen() throws IOException {
        GroqService service = serviceAnswering(new Answer(401, "{}"));
        assertThrows(GroqException.class, () -> service.complete("system", "fråga"));
        assertEquals(1, requests.size());
    }

    @Test
    void utanNyckelArSvaretAvstangt() {
        GroqService service = new GroqService("", List.of("openai/gpt-oss-120b"), URI.create("http://localhost:1/"));
        assertFalse(service.enabled());
        assertNull(service.model());
    }
}
