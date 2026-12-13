package dev.minecraftharness.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Map;
import java.util.TreeMap;

/**
 * Pure helpers that shrink old assistant tool-call arguments kept in conversation history.
 *
 * <p>{@code mc_build_batch} arguments (large ops arrays) are replaced by a small valid JSON
 * summary that preserves the label, coordinate mode, op count/types and finish flag, so the
 * model can still recall what it built. Other tools are only compacted when their argument
 * string is long.</p>
 */
public final class HistoryCompactor {

    public static final int GENERIC_COMPACT_THRESHOLD = 400;
    public static final int PREVIEW_CHARS = 160;

    private HistoryCompactor() {}

    /** Returns the original string when it is short/already compacted, otherwise a small JSON summary. */
    public static String compactToolArguments(String toolName, String arguments) {
        if (arguments == null || arguments.isBlank()) return arguments;
        JsonObject object = parseObject(arguments);
        if (object != null && object.has("compacted") && object.get("compacted").isJsonPrimitive()
            && object.get("compacted").getAsBoolean()) {
            return arguments;
        }
        if (object != null && "mc_build_batch".equals(toolName)) {
            return compactBuildBatch(object).toString();
        }
        if (arguments.length() <= GENERIC_COMPACT_THRESHOLD) return arguments;
        return compactGeneric(toolName, arguments).toString();
    }

    /** Summary of a build batch call: label, coordMode, anchorId, op count/types and finish. */
    public static JsonObject compactBuildBatch(JsonObject args) {
        JsonObject out = new JsonObject();
        out.addProperty("compacted", true);
        copyString(args, out, "label");
        copyString(args, out, "coordMode");
        copyString(args, out, "anchorId");
        copyString(args, out, "sortMode");
        if (args.has("ops") && args.get("ops").isJsonArray()) {
            JsonArray ops = args.getAsJsonArray("ops");
            out.addProperty("ops", ops.size());
            JsonObject types = new JsonObject();
            Map<String, Integer> counts = new TreeMap<>();
            for (JsonElement el : ops) {
                if (!el.isJsonObject()) continue;
                JsonObject op = el.getAsJsonObject();
                String type = op.has("type") && op.get("type").isJsonPrimitive()
                    ? op.get("type").getAsString() : "box";
                counts.merge(type, 1, Integer::sum);
            }
            counts.forEach(types::addProperty);
            out.add("opTypes", types);
        }
        if (args.has("finish") && args.get("finish").isJsonPrimitive()) {
            out.addProperty("finish", args.get("finish").getAsBoolean());
        }
        return out;
    }

    /** Generic small summary for any other oversized tool call. */
    public static JsonObject compactGeneric(String toolName, String arguments) {
        JsonObject out = new JsonObject();
        out.addProperty("compacted", true);
        out.addProperty("tool", toolName);
        out.addProperty("chars", arguments == null ? 0 : arguments.length());
        out.addProperty("preview", preview(arguments, PREVIEW_CHARS));
        return out;
    }

    private static JsonObject parseObject(String text) {
        try {
            JsonElement el = JsonParser.parseString(text);
            return el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static void copyString(JsonObject from, JsonObject to, String key) {
        if (from.has(key) && from.get(key).isJsonPrimitive()) {
            to.addProperty(key, from.get(key).getAsString());
        }
    }

    private static String preview(String text, int max) {
        if (text == null) return "";
        return text.length() <= max ? text : text.substring(0, max) + "...";
    }
}
