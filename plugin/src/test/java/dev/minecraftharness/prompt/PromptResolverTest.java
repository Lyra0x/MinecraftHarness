package dev.minecraftharness.prompt;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PromptResolverTest {

    @Test
    void sanitizesLocalNames() {
        assertNull(PromptResolver.sanitizeLocalName("../secret"));
        assertNull(PromptResolver.sanitizeLocalName("a/b"));
        assertNull(PromptResolver.sanitizeLocalName("a\\b"));
        assertNull(PromptResolver.sanitizeLocalName(".hidden"));
        assertNull(PromptResolver.sanitizeLocalName(".."));
        assertNull(PromptResolver.sanitizeLocalName(""));
        assertNull(PromptResolver.sanitizeLocalName("a b"));
        assertNull(PromptResolver.sanitizeLocalName("a".repeat(65)));
        assertEquals("oasis-lobby", PromptResolver.sanitizeLocalName("oasis-lobby"));
        assertEquals("oasis-lobby", PromptResolver.sanitizeLocalName("oasis-lobby.md"));
        assertEquals("a_b-2", PromptResolver.sanitizeLocalName("a_b-2"));
    }

    @Test
    void readsLocalPromptFile(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("oasis-lobby.md"), "# Hello\nBuild it.", StandardCharsets.UTF_8);
        PromptResolver resolver = new PromptResolver(dir, 1024, 1000, List.of());

        PromptResult result = resolver.resolve(new PromptSource(PromptSource.Kind.LOCAL, "oasis-lobby", ""));
        assertTrue(result.ok());
        assertEquals("# Hello\nBuild it.", result.text());
        assertEquals(List.of("oasis-lobby"), resolver.listLocalPromptNames());
    }

    @Test
    void rejectsTraversalOutsidePromptsDirectory(@TempDir Path dir) throws Exception {
        Path prompts = Files.createDirectory(dir.resolve("prompts"));
        Files.writeString(dir.resolve("secret.md"), "secret", StandardCharsets.UTF_8);
        PromptResolver resolver = new PromptResolver(prompts, 1024, 1000, List.of());

        PromptResult result = resolver.resolve(new PromptSource(PromptSource.Kind.LOCAL, "../secret", ""));
        assertFalse(result.ok());
        assertTrue(result.error().contains("invalid prompt name"));
    }

    @Test
    void rejectsSymlinkEscapingPromptsDirectory(@TempDir Path dir) throws Exception {
        Path prompts = Files.createDirectory(dir.resolve("prompts"));
        Path outside = dir.resolve("secret.md");
        Files.writeString(outside, "secret", StandardCharsets.UTF_8);
        try {
            Files.createSymbolicLink(prompts.resolve("leak.md"), outside);
        } catch (UnsupportedOperationException | IOException ex) {
            Assumptions.assumeTrue(false, "symlinks not supported: " + ex);
        }
        PromptResolver resolver = new PromptResolver(prompts, 1024, 1000, List.of());

        PromptResult result = resolver.resolve(new PromptSource(PromptSource.Kind.LOCAL, "leak", ""));
        assertFalse(result.ok());
        assertTrue(result.error().contains("outside the prompts directory"));
        assertTrue(resolver.listLocalPromptNames().isEmpty());
    }

    @Test
    void allowsSymlinkThatStaysInsidePromptsDirectory(@TempDir Path dir) throws Exception {
        Path prompts = Files.createDirectory(dir.resolve("prompts"));
        Path target = prompts.resolve("oasis-lobby.md");
        Files.writeString(target, "inside", StandardCharsets.UTF_8);
        try {
            Files.createSymbolicLink(prompts.resolve("alias.md"), target);
        } catch (UnsupportedOperationException | IOException ex) {
            Assumptions.assumeTrue(false, "symlinks not supported: " + ex);
        }
        PromptResolver resolver = new PromptResolver(prompts, 1024, 1000, List.of());

        PromptResult result = resolver.resolve(new PromptSource(PromptSource.Kind.LOCAL, "alias", ""));
        assertTrue(result.ok());
        assertEquals("inside", result.text());
    }

    @Test
    void rejectsOversizedLocalFile(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("big.md"), "x".repeat(2048), StandardCharsets.UTF_8);
        PromptResolver resolver = new PromptResolver(dir, 1024, 1000, List.of());

        PromptResult result = resolver.resolve(new PromptSource(PromptSource.Kind.LOCAL, "big", ""));
        assertFalse(result.ok());
        assertTrue(result.error().contains("too large"));
    }

    @Test
    void rejectsControlCharactersInLocalFile(@TempDir Path dir) throws Exception {
        Files.write(dir.resolve("bad.md"), new byte[]{'a', 0, 'b'});
        PromptResolver resolver = new PromptResolver(dir, 1024, 1000, List.of());

        PromptResult result = resolver.resolve(new PromptSource(PromptSource.Kind.LOCAL, "bad", ""));
        assertFalse(result.ok());
        assertTrue(result.error().contains("control character"));
    }

    @Test
    void reportsMissingLocalPrompt(@TempDir Path dir) {
        PromptResolver resolver = new PromptResolver(dir, 1024, 1000, List.of());
        PromptResult result = resolver.resolve(new PromptSource(PromptSource.Kind.LOCAL, "nope", ""));
        assertFalse(result.ok());
        assertTrue(result.error().contains("not found"));
    }
}
