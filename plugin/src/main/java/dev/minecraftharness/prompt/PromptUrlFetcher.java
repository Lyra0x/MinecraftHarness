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

/**
 * Downloads prompt text over HTTPS with SSRF, size, timeout, redirect and content-type guards.
 *
 * <p>Every hop, including each redirect target, passes through {@link #policyError(URI)}:
 * https only, optional host allow-list, and every DNS answer checked against
 * private/loopback/link-local/reserved ranges. No Bukkit dependency, so the policy and the
 * fetching machinery stay unit-testable.</p>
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
            return PromptResult.error("invalid URL: " + ex.getMessage());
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

    /** True for loopback, private, link-local, multicast, CGNAT and other non-public ranges. */
    public static boolean isBlockedAddress(InetAddress address) {
        if (address == null) return true;
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
            || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int first = bytes[0] & 0xFF;
            int second = bytes[1] & 0xFF;
            if (first == 0) return true;                                      // 0.0.0.0/8
            if (first == 100 && second >= 64 && second <= 127) return true;   // 100.64.0.0/10 (CGNAT)
            if (first == 192 && second == 0 && (bytes[2] & 0xFF) == 0) return true; // 192.0.0.0/24
            if (first == 198 && (second == 18 || second == 19)) return true;  // 198.18.0.0/15
            return first >= 240;                                             // 240.0.0.0/4 reserved
        }
        if (bytes.length == 16) {
            boolean mapped = true;
            for (int i = 0; i < 10; i++) {
                if (bytes[i] != 0) {
                    mapped = false;
                    break;
                }
            }
            if (mapped && (bytes[10] & 0xFF) == 0xFF && (bytes[11] & 0xFF) == 0xFF) {
                try {
                    return isBlockedAddress(InetAddress.getByAddress(
                        new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]}));
                } catch (UnknownHostException ex) {
                    return true;
                }
            }
            if ((bytes[0] & 0xFE) == 0xFC) return true;                       // fc00::/7 unique local
        }
        return false;
    }

    public static boolean isTextContentType(String contentType) {
        if (contentType == null) return false;
        String base = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return base.startsWith("text/");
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
            return PromptResult.ok(text);
        } catch (CharacterCodingException ex) {
            return PromptResult.error("response is not valid UTF-8");
        }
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
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(timeoutMs);
                connection.setReadTimeout(timeoutMs);
                connection.setRequestProperty("User-Agent", "MinecraftHarness-PromptFetcher");
                connection.setRequestProperty("Accept", "text/*");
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
                if (!isTextContentType(contentType)) {
                    return PromptResult.error("unsupported Content-Type: "
                        + (contentType == null ? "(none)" : contentType));
                }
                long length = connection.getContentLengthLong();
                if (length > maxBytes) {
                    return PromptResult.error("response too large (" + length + " > " + maxBytes + " bytes)");
                }
                try (InputStream in = connection.getInputStream()) {
                    byte[] data = readLimited(in, maxBytes);
                    if (data == null) {
                        return PromptResult.error("response too large (limit " + maxBytes + " bytes)");
                    }
                    return decodeUtf8(data);
                }
            } catch (IOException ex) {
                return PromptResult.error("download failed: " + ex.getMessage());
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
    }
}
