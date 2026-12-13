package dev.minecraftharness.prompt;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPOutputStream;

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
        server.createContext("/octet", exchange -> respond(exchange, 200, "application/octet-stream",
            "# Oasis\nBuild the lobby.".getBytes(StandardCharsets.UTF_8)));
        server.createContext("/no-type", exchange -> respond(exchange, 200, null,
            "no content type".getBytes(StandardCharsets.UTF_8)));
        server.createContext("/big", exchange -> respond(exchange, 200, "text/plain",
            "x".repeat(4096).getBytes(StandardCharsets.UTF_8)));
        server.createContext("/binary", exchange -> respond(exchange, 200, "application/zip",
            new byte[]{1, 2, 3}));
        server.createContext("/control", exchange -> respond(exchange, 200, "text/plain",
            new byte[]{'a', 0, 'b'}));
        server.createContext("/invalid-utf8", exchange -> respond(exchange, 200, "text/plain",
            new byte[]{(byte) 0xFF, (byte) 0xFE}));
        server.createContext("/gzip", exchange -> {
            byte[] compressed = gzip("compressed prompt".getBytes(StandardCharsets.UTF_8));
            exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
            exchange.getResponseHeaders().set("Content-Encoding", "gzip");
            exchange.sendResponseHeaders(200, compressed.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(compressed);
            }
        });
        server.createContext("/gzip-big", exchange -> {
            byte[] compressed = gzip("x".repeat(8192).getBytes(StandardCharsets.UTF_8));
            exchange.getResponseHeaders().set("Content-Type", "text/plain");
            exchange.getResponseHeaders().set("Content-Encoding", "gzip");
            exchange.sendResponseHeaders(200, compressed.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(compressed);
            }
        });
        server.createContext("/br", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "text/plain");
            exchange.getResponseHeaders().set("Content-Encoding", "br");
            exchange.sendResponseHeaders(200, 3);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(new byte[]{1, 2, 3});
            }
        });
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
        if (contentType != null) exchange.getResponseHeaders().set("Content-Type", contentType);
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

    private static byte[] gzip(byte[] input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
            gzip.write(input);
        }
        return out.toByteArray();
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
    void acceptsOctetStreamForMarkdownHosts() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/octet"), hop -> null);
        assertTrue(result.ok());
        assertEquals("# Oasis\nBuild the lobby.", result.text());
    }

    @Test
    void acceptsMissingContentType() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/no-type"), hop -> null);
        assertTrue(result.ok());
        assertEquals("no content type", result.text());
    }

    @Test
    void rejectsOversizedBody() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(64, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/big"), hop -> null);
        assertFalse(result.ok());
        assertTrue(result.error().contains("too large"));
    }

    @Test
    void rejectsNonPromptContentType() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/binary"), hop -> null);
        assertFalse(result.ok());
        assertTrue(result.error().contains("Content-Type"));
    }

    @Test
    void rejectsBinaryBodyEvenWhenOctetStreamCannotBeTrusted() {
        // The control-character validation is the second line of defence for octet-stream.
        assertFalse(PromptUrlFetcher.decodeUtf8(new byte[]{'a', 0, 'b'}).ok());
    }

    @Test
    void rejectsControlCharactersInBody() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/control"), hop -> null);
        assertFalse(result.ok());
        assertTrue(result.error().contains("control character"));
    }

    @Test
    void rejectsInvalidUtf8() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/invalid-utf8"), hop -> null);
        assertFalse(result.ok());
        assertTrue(result.error().contains("UTF-8"));
    }

    @Test
    void decompressesGzipResponses() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/gzip"), hop -> null);
        assertTrue(result.ok());
        assertEquals("compressed prompt", result.text());
    }

    @Test
    void appliesSizeLimitAfterGzipDecompression() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(256, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/gzip-big"), hop -> null);
        assertFalse(result.ok());
        assertTrue(result.error().contains("too large"));
    }

    @Test
    void rejectsUnsupportedContentEncoding() {
        PromptUrlFetcher fetcher = new PromptUrlFetcher(1024, 5000, List.of());
        PromptResult result = fetcher.fetch(base.resolve("/br"), hop -> null);
        assertFalse(result.ok());
        assertTrue(result.error().contains("Content-Encoding"));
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
        for (String blocked : List.of(
            "127.0.0.1", "10.1.2.3", "172.16.5.4", "192.168.0.1", "169.254.169.254",
            "0.0.0.0", "100.64.0.1", "192.0.0.9", "192.0.2.1", "192.31.196.1",
            "192.52.193.1", "192.88.99.1", "192.175.48.1", "198.18.0.1",
            "198.51.100.7", "198.97.38.9", "203.0.113.5", "240.0.0.1",
            "::1", "fe80::1", "fd00::1", "fec0::1", "ff02::1",
            "2001:db8::1", "2001:2::1", "2001:10::1", "2001:20::1", "2002::1",
            "2001:1::1", "2001:1::2", "2001:3::1", "2001:4:112::1",
            "2620:4f:8000::1", "3fff::1", "5f00::1",
            "100::1", "64:ff9b:1::1", "64:ff9b::7f00:1", "::ffff:10.0.0.1")) {
            assertTrue(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName(blocked)),
                blocked + " should be blocked");
        }
        for (String allowed : List.of(
            "8.8.8.8", "1.1.1.1", "93.184.216.34", "2606:4700:4700::1111",
            "2001:4860:4860::8888", "2001:1::3", "64:ff9b::808:808")) {
            assertFalse(PromptUrlFetcher.isBlockedAddress(InetAddress.getByName(allowed)),
                allowed + " should be allowed");
        }
    }

    @Test
    void acceptsTextAndOctetStreamContentTypes() {
        assertTrue(PromptUrlFetcher.isAllowedContentType("text/plain"));
        assertTrue(PromptUrlFetcher.isAllowedContentType("text/markdown; charset=utf-8"));
        assertTrue(PromptUrlFetcher.isAllowedContentType("application/octet-stream"));
        assertTrue(PromptUrlFetcher.isAllowedContentType(null));
        assertTrue(PromptUrlFetcher.isAllowedContentType("  "));
        assertFalse(PromptUrlFetcher.isAllowedContentType("application/zip"));
        assertFalse(PromptUrlFetcher.isAllowedContentType("image/png"));
    }

    @Test
    void readLimitedStopsAtLimit() throws IOException {
        byte[] input = "0123456789".getBytes(StandardCharsets.UTF_8);
        assertNull(PromptUrlFetcher.readLimited(new ByteArrayInputStream(input), 5));
        assertArrayEquals(input, PromptUrlFetcher.readLimited(new ByteArrayInputStream(input), 10));
        assertArrayEquals(input, PromptUrlFetcher.readLimited(new ByteArrayInputStream(input), 100));
    }

    @Test
    void utf8DecodingIsStrictAndRejectsControls() {
        assertTrue(PromptUrlFetcher.decodeUtf8("hi\r\n\tthere".getBytes(StandardCharsets.UTF_8)).ok());
        assertFalse(PromptUrlFetcher.decodeUtf8(new byte[]{(byte) 0xFF}).ok());
        assertFalse(PromptUrlFetcher.decodeUtf8(new byte[]{0}).ok());
        assertFalse(PromptUrlFetcher.decodeUtf8(new byte[]{7}).ok());
        assertFalse(PromptUrlFetcher.decodeUtf8(new byte[]{0x7F}).ok());
        assertFalse(PromptUrlFetcher.decodeUtf8("a\u0085b".getBytes(StandardCharsets.UTF_8)).ok());
    }

    @Test
    void masksCredentialsAndQueryForDisplay() {
        assertEquals("https://temp.ht1.top/kfdrac/oasis-lobby-god-prompt.md",
            PromptUrlFetcher.maskForDisplay(
                "https://temp.ht1.top/kfdrac/oasis-lobby-god-prompt.md?token=secret#frag"));
        assertEquals("https://example.com:8443/a/b",
            PromptUrlFetcher.maskForDisplay("https://user:pass@example.com:8443/a/b?x=1"));
        assertEquals("https://example.com/a",
            PromptUrlFetcher.maskForDisplay("https://user:pw@example.com/a?token=abc"));
    }

    @Test
    void sanitizesUrlsInsideErrorText() {
        assertEquals("https://example.com/path failed",
            PromptUrlFetcher.sanitizeErrorText("https://user:pw@example.com/path?token=abc failed"));
    }
}
