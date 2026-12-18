package se.elitrobban.dokumentlasaren.config;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Besökarens IP för taket på antal sökningar. Samma som i CarAdvice: Render ligger bakom
 * Cloudflare, som alltid skriver över CF-Connecting-IP, medan X-Forwarded-For kan fyllas i
 * fritt av den som anropar. Saknas headern (lokalt) används anslutningens egen adress.
 */
public final class ClientIp {

    private ClientIp() {}

    public static String of(HttpServletRequest request) {
        String cf = request.getHeader("CF-Connecting-IP");
        if (cf != null && !cf.isBlank()) {
            return cf.trim();
        }
        return request.getRemoteAddr();
    }
}
