package dev.minecraftharness.prompt;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PromptSourceTest {

    @Test
    void parsesUrlWithTrailingInstructions() {
        PromptSource source = PromptSource.parse("@https://temp.ht1.top/abc123 more detail here");
        assertNotNull(source);
        assertEquals(PromptSource.Kind.URL, source.kind());
        assertEquals("https://temp.ht1.top/abc123", source.target());
        assertEquals("more detail here", source.remainder());
        assertEquals("body\n\nmore detail here", source.appendRemainder("body"));
    }

    @Test
    void parsesLocalName() {
        PromptSource source = PromptSource.parse("@oasis-lobby");
        assertNotNull(source);
        assertEquals(PromptSource.Kind.LOCAL, source.kind());
        assertEquals("oasis-lobby", source.target());
        assertTrue(source.remainder().isEmpty());
        assertEquals("body", source.appendRemainder("body"));
    }

    @Test
    void plainPromptsAreNotSources() {
        assertNull(PromptSource.parse("build a house"));
        assertNull(PromptSource.parse("@"));
        assertNull(PromptSource.parse(null));
    }

    @Test
    void displayTargetMasksUrlSecrets() {
        PromptSource url = PromptSource.parse(
            "@https://user:pass@example.com/prompt.md?token=secret extra");
        assertNotNull(url);
        assertEquals("https://example.com/prompt.md", url.displayTarget());

        PromptSource local = PromptSource.parse("@oasis-lobby");
        assertNotNull(local);
        assertEquals("@oasis-lobby", local.displayTarget());
    }

    @Test
    void httpUrlIsParsedAsUrlSoPolicyCanRejectIt() {
        PromptSource source = PromptSource.parse("@http://example.com/x");
        assertNotNull(source);
        assertEquals(PromptSource.Kind.URL, source.kind());
    }
}
