package dev.minecraftharness.agent;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SnapshotSummaryTest {

    @Test
    void formatsPlayerPoseAndGazeBlock() {
        JsonObject ctx = JsonParser.parseString("""
            {
              "player": {
                "position": [-500.5, -60.0, -499.5],
                "eyePosition": [-500.5, -58.4, -499.5],
                "yaw": 0.0, "pitch": 12.5,
                "lookVector": [0.0, 0.21, 0.98]
              },
              "lookTarget": {
                "hit": true,
                "block": {
                  "pos": [-500, -60, -496],
                  "material": "sandstone",
                  "face": "NORTH",
                  "distance": 3.5
                },
                "placement": {"pos": [-500, -60, -495], "material": "air"},
                "nearbyMaterialCounts": {
                  "box": "right=-3..3, up=-2..2, forward=-1..1",
                  "counts": {"sandstone": 42, "cut_sandstone": 7}
                },
                "verticalSection": {
                  "axes": "cols=right(-5..+5), rows=up(+4..-4), origin=gaze block",
                  "legend": {".": "air", "A": "sandstone"},
                  "rows": ["...........", "....AAA...."]
                }
              }
            }
            """).getAsJsonObject();

        String text = SnapshotSummary.formatPlayerAndGaze(ctx);
        assertTrue(text.contains("Player exact: position=[-500.5,-60.0,-499.5]"));
        assertTrue(text.contains("eye=[-500.5,-58.4,-499.5]"));
        assertTrue(text.contains("yaw=0.0"));
        assertTrue(text.contains("pitch=12.5"));
        assertTrue(text.contains("PRIMARY referent"));
        assertTrue(text.contains("block pos=[-500,-60,-496]"));
        assertTrue(text.contains("material=sandstone"));
        assertTrue(text.contains("face=NORTH"));
        assertTrue(text.contains("distance=3.5"));
        assertTrue(text.contains("Placement cell on hit face"));
        assertTrue(text.contains("sandstone\":42"));
        assertTrue(text.contains("Gaze-block vertical section"));
        assertTrue(text.contains("legend="));
        assertTrue(text.contains("....AAA...."));
    }

    @Test
    void reportsNoHit() {
        JsonObject ctx = JsonParser.parseString("""
            {"lookTarget":{"hit":false}}
            """).getAsJsonObject();
        String text = SnapshotSummary.formatPlayerAndGaze(ctx);
        assertTrue(text.contains("no block hit within 64 blocks"));
        assertFalse(text.contains("PRIMARY referent"));
    }

    @Test
    void toleratesMissingFields() {
        assertTrue(SnapshotSummary.formatPlayerAndGaze(new JsonObject()).isEmpty());
    }
}
