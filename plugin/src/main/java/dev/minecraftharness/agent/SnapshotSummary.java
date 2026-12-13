package dev.minecraftharness.agent;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** Formats the exact player pose and gaze-target block for the standalone world snapshot. */
public final class SnapshotSummary {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private SnapshotSummary() {}

    public static String formatPlayerAndGaze(JsonObject ctx) {
        if (ctx == null) return "";
        StringBuilder sb = new StringBuilder();
        if (ctx.has("player") && ctx.get("player").isJsonObject()) {
            JsonObject p = ctx.getAsJsonObject("player");
            sb.append("- Player exact: position=").append(p.get("position"))
                .append(", eye=").append(p.get("eyePosition"))
                .append(", yaw=").append(p.get("yaw")).append(", pitch=").append(p.get("pitch"))
                .append(", lookVector=").append(p.get("lookVector")).append("\n");
        }
        if (ctx.has("lookTarget") && ctx.get("lookTarget").isJsonObject()) {
            JsonObject lt = ctx.getAsJsonObject("lookTarget");
            if (lt.has("hit") && lt.get("hit").isJsonPrimitive() && lt.get("hit").getAsBoolean()
                && lt.has("block") && lt.get("block").isJsonObject()) {
                JsonObject b = lt.getAsJsonObject("block");
                sb.append("- Gaze target (PRIMARY referent for 目の前/これ/ここ/front/this/here): block pos=")
                    .append(b.get("pos")).append(", material=").append(b.get("material").getAsString())
                    .append(", face=").append(b.get("face").getAsString());
                if (b.has("distance")) sb.append(", distance=").append(b.get("distance").getAsString());
                sb.append("\n");
                if (lt.has("placement") && lt.get("placement").isJsonObject()) {
                    JsonObject p = lt.getAsJsonObject("placement");
                    sb.append("  Placement cell on hit face: pos=").append(p.get("pos"))
                        .append(", material=").append(p.get("material").getAsString()).append("\n");
                }
                if (lt.has("nearbyMaterialCounts") && lt.get("nearbyMaterialCounts").isJsonObject()) {
                    JsonObject n = lt.getAsJsonObject("nearbyMaterialCounts");
                    sb.append("  Nearby materials (").append(n.get("box").getAsString()).append("): ")
                        .append(GSON.toJson(n.get("counts"))).append("\n");
                }
                if (lt.has("verticalSection") && lt.get("verticalSection").isJsonObject()) {
                    JsonObject vs = lt.getAsJsonObject("verticalSection");
                    sb.append("  Gaze-block vertical section: ").append(vs.get("axes").getAsString()).append("\n");
                    sb.append("    legend=").append(GSON.toJson(vs.get("legend"))).append("\n");
                    JsonArray rows = vs.has("rows") && vs.get("rows").isJsonArray()
                        ? vs.getAsJsonArray("rows") : new JsonArray();
                    for (var row : rows) {
                        sb.append("    ").append(row.getAsString()).append("\n");
                    }
                }
            } else {
                sb.append("- Gaze target: no block hit within 64 blocks; use player position and lookVector.\n");
            }
        }
        return sb.toString();
    }
}
