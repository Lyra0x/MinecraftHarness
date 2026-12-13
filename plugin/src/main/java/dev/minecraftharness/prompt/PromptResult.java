package dev.minecraftharness.prompt;

/** Outcome of resolving a prompt source: either the prompt text or a user-facing error reason. */
public record PromptResult(boolean ok, String text, String error) {

    public static PromptResult ok(String text) {
        return new PromptResult(true, text == null ? "" : text, null);
    }

    public static PromptResult error(String error) {
        return new PromptResult(false, null, error == null ? "unknown error" : error);
    }
}
