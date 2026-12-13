package dev.minecraftharness.prompt;

/** Validation shared by downloaded and local prompt bodies. */
public final class PromptText {

    private PromptText() {}

    /**
     * Returns a user-facing error when the text contains control characters other than
     * tab, CR and LF, otherwise {@code null}. Used together with strict UTF-8 decoding so a
     * binary payload cannot silently become a prompt just because its host reports it as
     * {@code application/octet-stream}.
     */
    public static String validate(String text) {
        if (text == null) return "prompt is empty";
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r' || c == '\t') continue;
            if (Character.isISOControl(c)) {
                return "prompt contains a disallowed control character (U+"
                    + String.format("%04X", (int) c) + ")";
            }
        }
        return null;
    }
}
