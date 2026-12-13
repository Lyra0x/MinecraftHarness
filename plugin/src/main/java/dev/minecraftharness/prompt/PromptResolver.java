package dev.minecraftharness.prompt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Resolves {@code @<https-url>} and {@code @<name>} prompt references.
 *
 * <p>Local names map to {@code <plugins>/MinecraftHarness/prompts/<name>.md}. Names are
 * restricted to {@code [A-Za-z0-9][A-Za-z0-9_-]*} so no separator or {@code ..} can ever
 * appear; the resolved path is additionally checked to stay inside the prompts directory.</p>
 */
public final class PromptResolver {

    private static final String LOCAL_SUFFIX = ".md";
    private static final int MAX_NAME_LENGTH = 64;

    private final Path promptsDirectory;
    private final int maxBytes;
    private final PromptUrlFetcher urlFetcher;

    public PromptResolver(Path promptsDirectory, int maxBytes, int timeoutMs, List<String> allowedHosts) {
        this.promptsDirectory = promptsDirectory.toAbsolutePath().normalize();
        this.maxBytes = maxBytes > 0 ? maxBytes : PromptUrlFetcher.DEFAULT_MAX_BYTES;
        this.urlFetcher = new PromptUrlFetcher(this.maxBytes, timeoutMs, allowedHosts);
    }

    /** Blocking (network or file IO): call from an async thread, then dispatch on the main thread. */
    public PromptResult resolve(PromptSource source) {
        if (source == null) return PromptResult.error("no prompt source");
        return switch (source.kind()) {
            case URL -> urlFetcher.fetchPromptUrl(source.target());
            case LOCAL -> readLocal(source.target());
        };
    }

    PromptResult readLocal(String rawName) {
        String name = sanitizeLocalName(rawName);
        if (name == null) {
            return PromptResult.error("invalid prompt name (use letters, digits, '_' or '-')");
        }
        Path file = promptsDirectory.resolve(name + LOCAL_SUFFIX).normalize();
        if (!file.startsWith(promptsDirectory)) {
            return PromptResult.error("invalid prompt path");
        }
        if (!Files.isRegularFile(file)) {
            return PromptResult.error("prompt not found: " + name + LOCAL_SUFFIX
                + " (put it in plugins/MinecraftHarness/prompts/)");
        }
        try {
            Path realDirectory = promptsDirectory.toRealPath();
            Path realFile = file.toRealPath();
            if (!realFile.startsWith(realDirectory)) {
                return PromptResult.error("invalid prompt path (resolves outside the prompts directory)");
            }
            long size = Files.size(realFile);
            if (size > maxBytes) {
                return PromptResult.error("prompt file too large (" + size + " > " + maxBytes + " bytes)");
            }
            String text = Files.readString(realFile, StandardCharsets.UTF_8);
            String controlError = PromptText.validate(text);
            return controlError == null ? PromptResult.ok(text) : PromptResult.error(controlError);
        } catch (IOException ex) {
            return PromptResult.error("cannot read prompt file: " + ex.getMessage());
        }
    }

    /**
     * Returns the bare prompt name, or {@code null} when it is not a safe local name.
     * A trailing {@code .md} is accepted and stripped.
     */
    public static String sanitizeLocalName(String rawName) {
        if (rawName == null) return null;
        String name = rawName.trim();
        if (name.endsWith(LOCAL_SUFFIX)) {
            name = name.substring(0, name.length() - LOCAL_SUFFIX.length());
        }
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) return null;
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9_-]*")) return null;
        return name;
    }

    /** Names available for tab completion, sorted; empty when the directory is missing. */
    public List<String> listLocalPromptNames() {
        if (!Files.isDirectory(promptsDirectory)) return List.of();
        try (Stream<Path> files = Files.list(promptsDirectory)) {
            Path realDirectory = promptsDirectory.toRealPath();
            return files.filter(Files::isRegularFile)
                .filter(path -> {
                    try {
                        return path.toRealPath().startsWith(realDirectory);
                    } catch (IOException ex) {
                        return false;
                    }
                })
                .map(path -> path.getFileName().toString())
                .filter(name -> name.endsWith(LOCAL_SUFFIX))
                .map(name -> name.substring(0, name.length() - LOCAL_SUFFIX.length()))
                .filter(name -> sanitizeLocalName(name) != null)
                .sorted()
                .toList();
        } catch (IOException ex) {
            return List.of();
        }
    }

    public Path promptsDirectory() {
        return promptsDirectory;
    }
}
