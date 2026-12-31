package com.narostudios.perfectanticheat.core;

import com.narostudios.perfectanticheat.api.CollisionContext;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Deterministic replay dataset runner measuring False Positive Rate (FPR) on legitimate
 * movement/PvP scenarios and True Positive detection + explainable confidence on cheater traces.
 */
class ReplayDatasetTest {
    private static final Pattern STRING_FIELD = Pattern.compile("\"([a-zA-Z0-9_]+)\":\"([^\"]*)\"");
    private static final Pattern NUMBER_FIELD = Pattern.compile("\"([a-zA-Z0-9_]+)\":(-?[0-9]+(?:\\.[0-9]+)?)");
    private static final Pattern BOOL_FIELD = Pattern.compile("\"([a-zA-Z0-9_]+)\":(true|false)");

    private List<ViolationEvent> runReplay(String resourcePath) throws Exception {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID playerId = UUID.randomUUID();
        List<ViolationEvent> emitted = new ArrayList<>();

        try (InputStream in = ReplayDatasetTest.class.getResourceAsStream(resourcePath)) {
            assertNotNull(in, "Missing replay dataset: " + resourcePath);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty()) {
                        continue;
                    }
                    String player = str(line, "player", "ReplayPlayer");
                    PacketType type = PacketType.valueOf(str(line, "type", "POSITION"));
                    long tNanos = (long) (num(line, "tMs", 50.0) * 1_000_000L);
                    double x = num(line, "x", 0.0);
                    double y = num(line, "y", 64.0);
                    double z = num(line, "z", 0.0);
                    float yaw = (float) num(line, "yaw", 0.0);
                    float pitch = (float) num(line, "pitch", 0.0);
                    boolean ground = bool(line, "ground", true);
                    boolean liquid = bool(line, "liquid", false);
                    boolean glide = bool(line, "glide", false);
                    double dist = num(line, "dist", 0.0);
                    long seq = (long) num(line, "seq", 1.0);

                    CollisionContext col = new CollisionContext(
                            bool(line, "groundSupport", ground),
                            bool(line, "headBlocked", false),
                            bool(line, "step", false),
                            bool(line, "honey", false),
                            bool(line, "cobweb", false),
                            bool(line, "soulSand", false)
                    );
                    EnvironmentContext env = new EnvironmentContext(
                            bool(line, "ice", false),
                            bool(line, "slime", false),
                            bool(line, "climbable", false),
                            bool(line, "speed", false),
                            bool(line, "jumpBoost", false),
                            bool(line, "kb", false),
                            num(line, "tps", 20.0),
                            EnvironmentContext.LATEST_PROTOCOL_VERSION,
                            false,
                            false,
                            col
                    );

                    PacketFrame frame = new PacketFrame(playerId, type, tNanos, x, y, z, yaw, pitch, ground, liquid, glide, dist, seq);
                    emitted.addAll(engine.process(player, frame, env));
                }
            }
        }
        return emitted;
    }

    @Test
    void legitimateMovementEdgeCasesReplayProducesZeroFalsePositives() throws Exception {
        List<ViolationEvent> events = runReplay("/replays/legit-movement-edge-cases.jsonl");
        assertTrue(events.isEmpty(), "Expected 0.0% FPR on legit movement edge-cases, got: " + events);
    }

    @Test
    void legitimatePvpAndWindChargeReplayProducesZeroFalsePositives() throws Exception {
        List<ViolationEvent> events = runReplay("/replays/legit-pvp-and-lag.jsonl");
        assertTrue(events.isEmpty(), "Expected 0.0% FPR on legit PvP & Wind Charge replay, got: " + events);
    }

    @Test
    void multiVectorCheaterReplayFlagsWithExplainableMultiFamilyConfidence() throws Exception {
        List<ViolationEvent> events = runReplay("/replays/cheater-multi-vector.jsonl");
        assertFalse(events.isEmpty(), "Blatant multi-vector cheater replay must emit violations");
        assertTrue(events.stream().anyMatch(e -> e.checkName().equals("Movement.Speed")));
        assertTrue(events.stream().anyMatch(e -> e.checkName().equals("Combat.ReachAndAura")));
        assertTrue(events.stream().allMatch(e -> e.evidence().contains("conf=") && e.evidence().contains("indep=")),
                "Every correlated violation must include explainable confidence breakdown");
    }

    private static String str(String json, String key, String fallback) {
        Matcher m = STRING_FIELD.matcher(json);
        while (m.find()) {
            if (m.group(1).equals(key)) return m.group(2);
        }
        return fallback;
    }

    private static double num(String json, String key, double fallback) {
        Matcher m = NUMBER_FIELD.matcher(json);
        while (m.find()) {
            if (m.group(1).equals(key)) return Double.parseDouble(m.group(2));
        }
        return fallback;
    }

    private static boolean bool(String json, String key, boolean fallback) {
        Matcher m = BOOL_FIELD.matcher(json);
        while (m.find()) {
            if (m.group(1).equals(key)) return Boolean.parseBoolean(m.group(2));
        }
        return fallback;
    }
}
