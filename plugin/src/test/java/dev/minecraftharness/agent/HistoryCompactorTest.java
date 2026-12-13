package dev.minecraftharness.agent;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HistoryCompactorTest {

    @Test
    void summarizesBuildBatchArguments() {
        String args = """
            {"anchorId":"last","coordMode":"world","label":"Oasis lobby","sortMode":"bottom_up",
             "ops":[{"type":"box"},{"type":"pillar"},{"type":"box"},{"type":"dome"}],"finish":false}
            """;
        String compacted = HistoryCompactor.compactToolArguments("mc_build_batch", args);
        JsonObject out = JsonParser.parseString(compacted).getAsJsonObject();
        assertTrue(out.get("compacted").getAsBoolean());
        assertEquals("Oasis lobby", out.get("label").getAsString());
        assertEquals("world", out.get("coordMode").getAsString());
        assertEquals("last", out.get("anchorId").getAsString());
        assertEquals(4, out.get("ops").getAsInt());
        assertEquals(2, out.getAsJsonObject("opTypes").get("box").getAsInt());
        assertEquals(1, out.getAsJsonObject("opTypes").get("pillar").getAsInt());
        assertEquals(1, out.getAsJsonObject("opTypes").get("dome").getAsInt());
        assertFalse(out.get("finish").getAsBoolean());
        assertTrue(compacted.length() < args.length());
    }

    @Test
    void genericLongArgumentsAreTruncatedWithPreview() {
        String args = "{\"data\":\"" + "x".repeat(1000) + "\"}";
        String compacted = HistoryCompactor.compactToolArguments("mc_inspect_world", args);
        JsonObject out = JsonParser.parseString(compacted).getAsJsonObject();
        assertTrue(out.get("compacted").getAsBoolean());
        assertEquals("mc_inspect_world", out.get("tool").getAsString());
        assertEquals(args.length(), out.get("chars").getAsInt());
        assertTrue(out.get("preview").getAsString().endsWith("..."));
        assertTrue(compacted.length() < args.length());
    }

    @Test
    void shortGenericArgumentsAreUnchanged() {
        String args = "{\"anchorId\":\"last\"}";
        assertEquals(args, HistoryCompactor.compactToolArguments("mc_fx", args));
    }

    @Test
    void alreadyCompactedArgumentsAreUnchanged() {
        String compacted = "{\"compacted\":true,\"ops\":12}";
        assertEquals(compacted, HistoryCompactor.compactToolArguments("mc_build_batch", compacted));
    }

    @Test
    void invalidLongArgumentsFallBackToGenericSummary() {
        String args = "not-json-" + "y".repeat(800);
        String compacted = HistoryCompactor.compactToolArguments("mc_build_batch", args);
        JsonObject out = JsonParser.parseString(compacted).getAsJsonObject();
        assertTrue(out.get("compacted").getAsBoolean());
        assertEquals("mc_build_batch", out.get("tool").getAsString());
        assertTrue(out.get("preview").getAsString().startsWith("not-json-"));
    }

    @Test
    void emptyArgumentsAreUnchanged() {
        assertEquals("", HistoryCompactor.compactToolArguments("mc_build_batch", ""));
        assertNull(HistoryCompactor.compactToolArguments("mc_build_batch", null));
    }
}
