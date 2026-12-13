package dev.minecraftharness.prompt;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PromptUrlFetcherTest {

    private HttpServer server;
    private URI base;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ok", exchange -> respond(exchange, 200, "text/markdown; charset=utf-8",
            "hello prompt".getBytes(StandardCharsets.UTF_8)));
        server.createContext("/big", exchange -> respond(exchange, 200, "text/plain",
            "x".repeat(4096).getBytes(StandardCharsets.UTF_8)));
        server.createContext("/binary", exchange -> respond(exchange, 200, "application/octet-stream",
            new byte[]{1, 2, 3}));
        server.createContext("/invalid-utf8", exchange -> respond(exchange, 200, "text/plain",
            new byte[]{(byte) 0xFF, (byte) 0xFE}));
        server.createContext("/redirect", exchange -> redirect(exchange, "/ok"));
        server.createContext("/loop", exchange -> redirect(exchange, "/loop"));
        server.createContext("/evil", exchange -> respond(exchange, 200, "text/plain",
            "evil".getBytes(StandardCharsets.UTF_8)));
        server.createContext("/redirect-evil", exchange -> redirect(exchange, "/evil"));
        server.start();
        base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status,
                                String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static void redirect(com.sun.net.httpserver.HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(302, -1);
        exchange.close();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void fetchesTextPrompt() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/ok"), hop -> null);
        assertTrue(result.ok());
        assertEquals("hello prompt", result.text());
    }

    @Test
    void rejectsOversizedBody() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(64, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/big"), hop -> null);
        assertFalse(result.ok());
        assertTrue(result.error().contains("too large"));
    }

    @Test
    void rejectsNonTextContentType() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/binary"), hop -> null);
        assertFalse(result.ok());
        assertTrue(result.error().contains("Content-Type"));
    }

    @Test
    void rejectsInvalidUtf8() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/invalid-utf8"), hop -> null);
        assertFalse(result.ok());
        assertTrue(result.error().contains("UTF-8"));
    }

    @Test
    void followsRedirect() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/redirect"), hop -> null);
        assertTrue(result.ok());
        assertEquals("hello prompt", result.text());
    }

    @Test
    void stopsAfterMaxRedirects() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/loop"), hop -> null);
        assertFalse(result.ok());
        assertTrue(result.error().contains("too many redirects"));
    }

    @Test
    void revalidatesEveryRedirectTarget() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        List<String> seen = new ArrayList<>();
        PromptResult result = fetcher.fetch(base.resolve("/redirect-evil"), hop -> {
            seen.add(hop.getPath());
            return "/evil".equals(hop.getPath()) ? "blocked by test policy" : null;
        });
        assertFalse(result.ok());
        assertEquals("blocked by test policy", result.error());
        assertTrue(seen.contains("/redirect-evil"));
        assertTrue(seen.contains("/evil"));
    }

    @Test
    void rejectsNonHttpsSchemes() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult http = fetcher.fetchPromptUrl("http://example.com/prompt.md");
        assertFalse(http.ok());
        assertTrue(http.error().contains("https"));
        PromptResult ftp = fetcher.fetchPromptUrl("ftp://example.com/prompt.md");
        assertFalse(ftp.ok());
        assertTrue(ftp.error().contains("https"));
    }

    @Test
    void rejectsMalformedUrl() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetchPromptUrl("not a url");
        assertFalse(result.ok());
        assertTrue(result.error().contains("invalid URL"));
    }

    @Test
    void hostAllowListMatchesExactlyAndWildcards() {
        PromptUrlFetcher restricted = new PromptUrlFetcher(1024, 5000,
            List.of("temp.ht1.top", "*.example.com"));
        assertTrue(restricted.hostAllowed("temp.ht1.top"));
        assertTrue(restricted.hostAllowed("TEMP.HT1.TOP"));
        assertTrue(restricted.hostAllowed("a.example.com"));
        assertFalse(restricted.hostAllowed("example.com"));
        assertFalse(restricted.hostAllowed("evil.com"));

        PromptUrlFetcher open = new PromptUrlFetcher(1024, 5000, List.of());
        assertTrue(open.hostAllowed("anything.example"));
    }

    @Test
    void policyRejectsHttpAndDisallowedHosts() {
        PromptUrlFetcher restricted = new PromptUrlFetcher(1024, 5000, List.of("temp.ht1.top"));
        assertTrue(restricted.policyError(URI.create("http://temp.ht1.top/x")).contains("https"));
        assertTrue(restricted.policyError(URI.create("https://other.example/x")).contains("not allowed"));
    }

    @Test
    void blocksPrivateAndReservedAddresses() throws Exception {
        assertTrue(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("127.0.0.1")));
        assertTrue(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("10.1.2.3")));
        assertTrue(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("172.16.5.4")));
        assertTrue(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("192.168.0.1")));
        assertTrue(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("169.254.169.254")));
        assertTrue(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("0.0.0.0")));
        assertTrue(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("100.64.0.1")));
        assertTrue(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("::1")));
        assertTrue(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("fe80::1")));
        assertTrue(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("fd00::1")));
        assertFalse(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("8.8.8.8")));
        assertFalse(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("1.1.1.1")));
        assertFalse(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName("2606:4700:4700::1111")));
    }

    @Test
    void acceptsOnlyTextContentTypes() {
        assertTrue(PromptUrlFetcher.isTextContentType("text/plain"));
        assertTrue(PromptUrlFetcher.isTextContentType("text/markdown; charset=utf-8"));
        assertFalse(PromptUrlFetcher.isTextContentType("application/octet-stream"));
        assertFalse(PromptUrlFetcher.isTextContentType(null));
    }

    @Test
    void readLimitedStopsAtLimit() throws IOException {
        byte[] input = "0123456789".getBytes(StandardCharsets.UTF_8);
        assertNull(PromptUrlFetcher.readLimited(new ByteArrayInputStream(input), 5));
        assertArrayEquals(input, PromptUrlFetcher.readLimited(new ByteArrayInputStream(input), 10));
        assertArrayEquals(input, PromptUrlFetcher.readLimited(new ByteArrayInputStream(input), 100));
    }

    @Test
    void utf8DecodingIsStrict() {
        assertTrue(PromptUrlFetcher.decodeUtf8("hi".getBytes(StandardCharsets.UTF_8)).ok());
        assertFalse(PromptUrlFetcher.decodeUtf8(new byte[]{(byte) 0xFF}).ok());
    }
}
