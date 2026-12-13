package dev.minecraftharness.agent;

import java.util.Locale;

/** Pure retry/limit decisions for the standalone agent (kept free of Bukkit for unit tests). */
public final class AgentRetryPolicy {

    public static final int DEFAULT_MAX_COMPLETION_TOKENS = 65536;
    public static final int MIN_COMPLETION_TOKENS = 1024;
    public static final int MAX_CORRECTIVE_RETRIES = 3;

    private AgentRetryPolicy() {}

    /** True when a provider rejected the request because the output/token budget was too large. */
    public static boolean isTokenLimitError(String errorText) {
        if (errorText == null || errorText.isBlank()) return false;
        String e = errorText.toLowerCase(Locale.ROOT);
        boolean mentionsBudget = e.contains("max_completion_tokens")
            || e.contains("max_tokens")
            || e.contains("maximum context length")
            || e.contains("context_length_exceeded")
            || e.contains("too many tokens")
            || e.contains("token limit");
        boolean rejected = e.contains("exceed")
            || e.contains("too large")
            || e.contains("too many")
            || e.contains("maximum")
            || e.contains("limit")
            || e.contains("reduce")
            || e.contains("invalid value")
            || e.contains("must be less")
            || e.contains("out of range");
        return mentionsBudget && rejected;
    }

    /** Halves the output budget, never below the minimum. */
    public static int reducedCompletionBudget(int current) {
        return Math.max(MIN_COMPLETION_TOKENS, current / 2);
    }

    public static boolean isTruncated(String finishReason) {
        return finishReason != null && finishReason.equalsIgnoreCase("length");
    }

    public static boolean shouldCorrectMissingToolCall(boolean anyToolCall, int usedCorrections) {
        return !anyToolCall && usedCorrections < MAX_CORRECTIVE_RETRIES;
    }
}
