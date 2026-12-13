package dev.minecraftharness.prompt;

/**
 * Parsed {@code @...} prompt reference.
 *
 * <p>{@code @https://example.com/prompt.md extra instructions} becomes a URL source whose
 * remainder is appended after the downloaded text. {@code @oasis-lobby} is a local source
 * resolved against {@code plugins/MinecraftHarness/prompts/}.</p>
 */
public record PromptSource(Kind kind, String target, String remainder) {

    public enum Kind { URL, LOCAL }

    /** Returns {@code null} when the prompt does not start with a usable {@code @} reference. */
    public static PromptSource parse(String rawPrompt) {
        if (rawPrompt == null) return null;
        String text = rawPrompt.trim();
        if (!text.startsWith("@") || text.length() < 2) return null;
        int end = 1;
        while (end < text.length() && !Character.isWhitespace(text.charAt(end))) end++;
        String target = text.substring(1, end);
        if (target.isEmpty()) return null;
        String remainder = text.substring(end).trim();
        Kind kind = target.contains("://") ? Kind.URL : Kind.LOCAL;
        return new PromptSource(kind, target, remainder);
    }

    /** Appends any instructions that followed the reference to the resolved prompt body. */
    public String appendRemainder(String body) {
        String base = body == null ? "" : body;
        if (remainder.isEmpty()) return base;
        if (base.isEmpty()) return remainder;
        return base + "\n\n" + remainder;
    }

    /** Reference text safe to show in chat: URL userinfo/query are masked. */
    public String displayTarget() {
        if (kind == Kind.URL) return PromptUrlFetcher.maskForDisplay(target);
        return "@" + target;
    }
}
