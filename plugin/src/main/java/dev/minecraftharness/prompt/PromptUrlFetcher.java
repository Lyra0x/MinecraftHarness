package dev.minecraftharness.prompt;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.zip.GZIPInputStream;

/**
 * Downloads prompt text over HTTPS with SSRF, size, timeout, redirect and content-type guards.
 *
 * <p>Every hop, including each redirect target, passes through {@link #policyError(URI)}:
 * https only, optional host allow-list, and every DNS answer checked against
 * private/loopback/link-local/reserved ranges. No Bukkit dependency, so the policy and the
 * fetching machinery stay unit-testable.</p>
 *
 * <p><b>DNS rebinding limitation:</b> the policy check resolves the host, but
 * {@link HttpURLConnection} resolves it again when it connects, so validation and connection are
 * not atomic (TOCTOU). Pinning the validated address would require a custom TLS stack that keeps
 * SNI and certificate hostname verification intact, which is intentionally not attempted here.
 * Use {@code promptUrl.allowedHosts} to limit downloads to hosts you trust.</p>
 */
public final class PromptUrlFetcher {

    public static final int MAX_REDIRECTS = 3;
    public static final int DEFAULT_MAX_BYTES = 64 * 1024;
    public static final int DEFAULT_TIMEOUT_MS = 10_000;

    private final int maxBytes;
    private final int timeoutMs;
    private final List<String> allowedHosts;

    public PromptUrlFetcher(int maxBytes, int timeoutMs, List<String> allowedHosts) {
        this.maxBytes = maxBytes > 0 ? maxBytes : DEFAULT_MAX_BYTES;
        this.timeoutMs = timeoutMs > 0 ? timeoutMs : DEFAULT_TIMEOUT_MS;
        this.allowedHosts = allowedHosts == null ? List.of() : List.copyOf(allowedHosts);
    }

    public PromptResult fetchPromptUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) return PromptResult.error("URL is empty");
        URI uri;
        try {
            uri = new URI(rawUrl.trim());
        } catch (URISyntaxException ex) {
            return PromptResult.error("invalid URL");
        }
        return fetch(uri, this::policyError);
    }

    /**
     * Validates one hop of the request. Returns {@code null} when the URI may be requested,
     * otherwise a user-facing reason.
     */
    String policyError(URI uri) {
        String scheme = uri.getScheme();
        if (scheme == null || !scheme.equalsIgnoreCase("https")) {
            return "only https URLs are allowed (got " + (scheme == null ? "no scheme" : scheme) + ")";
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) return "URL has no host";
        if (!hostAllowed(host)) {
            return "host not allowed: " + host + " (add it to promptUrl.allowedHosts in config.yml)";
        }
        return resolveAddressError(host);
    }

    boolean hostAllowed(String host) {
        if (allowedHosts.isEmpty()) return true;
        String candidate = host.toLowerCase(Locale.ROOT);
        for (String entry : allowedHosts) {
            if (entry == null) continue;
            String rule = entry.trim().toLowerCase(Locale.ROOT);
            if (rule.isEmpty()) continue;
            if (rule.startsWith("*.")) {
                if (candidate.endsWith(rule.substring(1))) return true;
            } else if (candidate.equals(rule)) {
                return true;
            }
        }
        return false;
    }

    /** Resolves the host now so a blocked DNS answer is rejected before connecting. */
    static String resolveAddressError(String host) {
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException ex) {
            return "cannot resolve host: " + host;
        }
        for (InetAddress address : addresses) {
            if (isBlockedAddress(address)) {
                return "refusing to connect to private or reserved address "
                    + address.getHostAddress() + " (" + host + ")";
            }
        }
        return null;
    }

    /** True for loopback, private, link-local, multicast, documentation and other non-public ranges. */
    public static boolean isBlockedAddress(InetAddress address) {
        if (address == null) return true;
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
            || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] b = address.getAddress();
        if (b.length == 4) {
            int first = b[0] & 0xFF;
            int second = b[1] & 0xFF;
            int third = b[2] & 0xFF;
            if (first == 0) return true;                                      // 0.0.0.0/8
            if (first == 100 && second >= 64 && second <= 127) return true;   // 100.64.0.0/10 CGNAT
            if (first == 192 && second == 0 && third == 0) return true;       // 192.0.0.0/24
            if (first == 192 && second == 0 && third == 2) return true;       // 192.0.2.0/24 TEST-NET-1
            if (first == 192 && second == 31 && third == 196) return true;    // 192.31.196.0/24 AS112
            if (first == 192 && second == 52 && third == 193) return true;    // 192.52.193.0/24 AMT
            if (first == 192 && second == 88 && third == 99) return true;     // 192.88.99.0/24 6to4 relay
            if (first == 192 && second == 175 && third == 48) return true;    // 192.175.48.0/24 AS112
            if (first == 198 && (second == 18 || second == 19)) return true;  // 198.18.0.0/15 benchmark
            if (first == 198 && second == 51 && third == 100) return true;    // 198.51.100.0/24 TEST-NET-2
            if (first == 198 && second == 97 && third == 38) return true;     // 198.97.38.0/24
            if (first == 203 && second == 0 && third == 113) return true;     // 203.0.113.0/24 TEST-NET-3
            return first >= 240;                                             // 240.0.0.0/4 reserved
        }
        if (b.length == 16) {
            if (isIpv4Mapped(b)) {
                return isBlockedAddress(ipv4(b, 12));
            }
            if (prefix(b, 0x00, 0x64, 0xFF, 0x9B) && zeroes(b, 4, 8)) {
                // 64:ff9b::/96 NAT64: the low 32 bits are the embedded IPv4 address.
                return isBlockedAddress(ipv4(b, 12));
            }
            if (prefix(b, 0x00, 0x64, 0xFF, 0x9B, 0x00, 0x01)) return true;   // 64:ff9b:1::/48 local NAT64
            if (prefix(b, 0x01, 0x00)) return true;                           // 100::/64 discard-only
            if (prefix(b, 0x20, 0x01, 0x00, 0x01) && zeroes(b, 4, 11)
                && (b[15] == 1 || b[15] == 2)) return true;                    // 2001:1::1 PCP, 2001:1::2 TURN
            if (prefix(b, 0x20, 0x01, 0x00, 0x03)) return true;               // 2001:3::/32 AMT
            if (prefix(b, 0x20, 0x01, 0x00, 0x04, 0x01, 0x12)) return true;   // 2001:4:112::/48 AS112
            if (prefix(b, 0x20, 0x01, 0x0D, 0xB8)) return true;               // 2001:db8::/32 documentation
            if (prefix(b, 0x20, 0x01, 0x00, 0x02, 0x00, 0x00)) return true;     // 2001:2::/48 benchmark
            if (prefix(b, 0x20, 0x01, 0x00, 0x10) && (b[4] & 0xF0) == 0) return true; // 2001:10::/28 ORCHIDv1
            if (prefix(b, 0x20, 0x01, 0x00, 0x20) && (b[4] & 0xF0) == 0) return true; // 2001:20::/28 ORCHIDv2
            if (prefix(b, 0x20, 0x02)) return true;                           // 2002::/16 6to4
            if (prefix(b, 0x26, 0x20, 0x00, 0x4F, 0x80, 0x00)) return true;   // 2620:4f:8000::/48 AS112-v6
            if (b[0] == 0x3F && (b[1] & 0xFF) == 0xFF && (b[2] & 0xF0) == 0x00) return true; // 3fff::/20 documentation
            if (prefix(b, 0x5F, 0x00)) return true;                           // 5f00::/16 SRv6 SIDs
            if ((b[0] & 0xFE) == 0xFC) return true;                           // fc00::/7 unique local
            if (zeroes(b, 0, 12)) return true;                                // ::/96 IPv4-compatible
        }
        return false;
    }

    private static boolean isIpv4Mapped(byte[] b) {
        for (int i = 0; i < 10; i++) {
            if (b[i] != 0) return false;
        }
        return (b[10] & 0xFF) == 0xFF && (b[11] & 0xFF) == 0xFF;
    }

    private static boolean zeroes(byte[] b, int from, int length) {
        for (int i = from; i < from + length; i++) {
            if (b[i] != 0) return false;
        }
        return true;
    }

    private static boolean prefix(byte[] b, int... prefix) {
        if (b.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if ((b[i] & 0xFF) != prefix[i]) return false;
        }
        return true;
    }

    private static InetAddress ipv4(byte[] b, int offset) {
        try {
            return InetAddress.getByAddress(new byte[]{b[offset], b[offset + 1], b[offset + 2], b[offset + 3]});
        } catch (UnknownHostException ex) {
            return null;
        }
    }

    /**
     * Text and generic binary-download content types are accepted because temporary file hosts
     * commonly serve Markdown as {@code application/octet-stream}. The body is still validated as
     * strict UTF-8 without disallowed control characters, so a real binary payload is rejected.
     */
    public static boolean isAllowedContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) return true;
        String base = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return base.startsWith("text/") || base.equals("application/octet-stream");
    }

    /** Reads at most {@code maxBytes}; returns {@code null} when the stream is larger. */
    public static byte[] readLimited(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) return null;
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    static PromptResult decodeUtf8(byte[] data) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(data))
                .toString();
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') text = text.substring(1);
            String controlError = PromptText.validate(text);
            return controlError == null ? PromptResult.ok(text) : PromptResult.error(controlError);
        } catch (CharacterCodingException ex) {
            return PromptResult.error("response is not valid UTF-8");
        }
    }

    /** Scheme/host/port/path only: drops userinfo, query and fragment for chat display. */
    public static String maskForDisplay(String rawUrl) {
        if (rawUrl == null) return "(url)";
        String trimmed = rawUrl.trim();
        try {
            URI uri = new URI(trimmed);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme != null && host != null) {
                StringBuilder out = new StringBuilder(scheme).append("://").append(host);
                if (uri.getPort() != -1) out.append(':').append(uri.getPort());
                String path = uri.getRawPath();
                if (path != null) out.append(path);
                return out.toString();
            }
        } catch (URISyntaxException ignored) {
            // Fall through to the string-based cleanup below.
        }
        String text = trimmed;
        int query = text.indexOf('?');
        if (query >= 0) text = text.substring(0, query);
        int fragment = text.indexOf('#');
        if (fragment >= 0) text = text.substring(0, fragment);
        int schemeEnd = text.indexOf("://");
        if (schemeEnd >= 0) {
            int at = text.indexOf('@', schemeEnd + 3);
            int slash = text.indexOf('/', schemeEnd + 3);
            if (at >= 0 && (slash < 0 || at < slash)) {
                text = text.substring(0, schemeEnd + 3) + text.substring(at + 1);
            }
        }
        return text;
    }

    /** Removes credentials and query strings from any URLs that appear in error text. */
    static String sanitizeErrorText(String message) {
        if (message == null) return "unknown error";
        String text = message.replaceAll("(?i)(https?://)[^\\s/?#@]+@", "$1");
        return text.replaceAll("(?i)(https?://[^\\s?#]+)\\?[^\\s#]*", "$1");
    }

    /**
     * Fetches {@code start}, following at most {@link #MAX_REDIRECTS} redirects.
     * {@code hopValidator} runs on every URI before it is requested.
     */
    PromptResult fetch(URI start, Function<URI, String> hopValidator) {
        URI current = start;
        for (int hop = 0; ; hop++) {
            String hopError = hopValidator.apply(current);
            if (hopError != null) return PromptResult.error(hopError);
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) current.toURL().openConnection();
                // HttpURLConnection re-resolves the host on connect (see the class comment).
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(timeoutMs);
                connection.setReadTimeout(timeoutMs);
                connection.setRequestProperty("User-Agent", "MinecraftHarness-PromptFetcher");
                connection.setRequestProperty("Accept", "text/*, application/octet-stream");
                int status = connection.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = connection.getHeaderField("Location");
                    if (location == null || location.isBlank()) {
                        return PromptResult.error("redirect without Location header");
                    }
                    if (hop >= MAX_REDIRECTS) {
                        return PromptResult.error("too many redirects (max " + MAX_REDIRECTS + ")");
                    }
                    current = current.resolve(location.trim());
                    continue;
                }
                if (status != HttpURLConnection.HTTP_OK) {
                    return PromptResult.error("HTTP " + status);
                }
                String contentType = connection.getContentType();
                if (!isAllowedContentType(contentType)) {
                    return PromptResult.error("unsupported Content-Type: "
                        + (contentType == null ? "(none)" : contentType));
                }
                long length = connection.getContentLengthLong();
                if (length > maxBytes) {
                    return PromptResult.error("response too large (" + length + " > " + maxBytes + " bytes)");
                }
                String contentEncoding = connection.getHeaderField("Content-Encoding");
                try (InputStream raw = connection.getInputStream()) {
                    InputStream in = raw;
                    if (contentEncoding != null) {
                        String encoding = contentEncoding.trim().toLowerCase(Locale.ROOT);
                        if (encoding.equals("gzip") || encoding.equals("x-gzip")) {
                            in = new GZIPInputStream(raw);
                        } else if (!encoding.isEmpty() && !encoding.equals("identity")) {
                            return PromptResult.error("unsupported Content-Encoding: " + contentEncoding);
                        }
                    }
                    byte[] data = readLimited(in, maxBytes);
                    if (data == null) {
                        return PromptResult.error("response too large (limit " + maxBytes + " bytes)");
                    }
                    return decodeUtf8(data);
                }
            } catch (IOException ex) {
                return PromptResult.error("download failed: " + sanitizeErrorText(ex.getMessage()));
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
    }
}
