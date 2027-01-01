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

    @Test
    void expandedReplayCorpusReportsPrecisionRecallFprTpr() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        int legitTotal = 0;
        int falsePositives = 0;
        int cheatTotal = 0;
        int truePositives = 0;

        long t = 1_000_000_000L;

        // 1. Legit Elytra glide (gliding=true)
        legitTotal++;
        UUID elytraId = UUID.randomUUID();
        boolean elytraFp = false;
        for (int i = 0; i < 6; i++) {
            var res = engine.process("LegitElytra", new PacketFrame(elytraId, PacketType.POSITION, t + i * 50_000_000L, i * 1.4, 80.0 - i * 0.12, 0.0, 0f, 0f, false, false, true, 0.0, i + 1L));
            if (!res.isEmpty()) elytraFp = true;
        }
        if (elytraFp) falsePositives++;

        // 2. Legit Boat on Blue Ice (onIce=true)
        legitTotal++;
        UUID iceBoatId = UUID.randomUUID();
        boolean boatFp = false;
        EnvironmentContext iceEnv = new EnvironmentContext(true, false, false, false, false, false, 20.0, 769, false, false, com.narostudios.perfectanticheat.api.CollisionContext.NONE);
        for (int i = 0; i < 6; i++) {
            var res = engine.process("IceBoat", new PacketFrame(iceBoatId, PacketType.VEHICLE_MOVE, t + i * 50_000_000L, i * 1.9, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, i + 1L), iceEnv);
            if (!res.isEmpty()) boatFp = true;
        }
        if (boatFp) falsePositives++;

        // 3. Legit High Latency (320ms RTT) + Low TPS (17.5) normal walk
        legitTotal++;
        UUID lagId = UUID.randomUUID();
        var lagState = engine.stateEngine().getOrCreate(lagId);
        lagState.registerPendingPing(1L, t);
        lagState.completePendingPing(1L, t + 320_000_000L);
        EnvironmentContext lagEnv = new EnvironmentContext(false, false, false, false, false, false, 17.5, 769, false, false, com.narostudios.perfectanticheat.api.CollisionContext.NONE);
        boolean lagFp = false;
        for (int i = 0; i < 6; i++) {
            var res = engine.process("Lagger", new PacketFrame(lagId, PacketType.POSITION, t + i * 50_000_000L, i * 0.25, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, i + 1L), lagEnv);
            if (!res.isEmpty()) lagFp = true;
        }
        if (lagFp) falsePositives++;

        // 4. Cheater NoSlow
        cheatTotal++;
        UUID noSlowId = UUID.randomUUID();
        engine.process("NoSlow", new PacketFrame(noSlowId, PacketType.USE_ITEM, t, 0, 64, 0, 0f, 0f, true, false, false, 0.0, 1L));
        boolean noSlowTp = false;
        for (int i = 1; i <= 12; i++) {
            if (!engine.process("NoSlow", new PacketFrame(noSlowId, PacketType.POSITION, t + i * 50_000_000L, i * 0.30, 64, 0, 0f, 0f, true, false, false, 0.0, i + 1L)).isEmpty()) {
                noSlowTp = true;
            }
        }
        if (noSlowTp || engine.violationEngine().currentVl(noSlowId, "Movement.NoSlow") > 0.0) {
            truePositives++;
        }

        // 5. Cheater BoatFly / VehicleSpeed
        cheatTotal++;
        UUID boatCheatId = UUID.randomUUID();
        boolean boatTp = false;
        for (int i = 0; i <= 8; i++) {
            if (!engine.process("BoatCheat", new PacketFrame(boatCheatId, PacketType.VEHICLE_MOVE, t + i * 50_000_000L, i * 1.8, 64, 0, 0f, 0f, false, true, false, 0.0, i + 1L)).isEmpty()) {
                boatTp = true;
            }
        }
        if (boatTp || engine.violationEngine().currentVl(boatCheatId, "Movement.Vehicle") > 0.0) {
            truePositives++;
        }

        double fpr = (double) falsePositives / legitTotal;
        double tpr = (double) truePositives / cheatTotal;
        double precision = (double) truePositives / Math.max(1, truePositives + falsePositives);
        assertEquals(0.0, fpr, 1e-9, "FPR on synthetic expanded corpus must be 0.0");
        assertEquals(1.0, tpr, 1e-9, "TPR on synthetic expanded corpus must be 1.0");
        assertEquals(1.0, precision, 1e-9, "Precision on synthetic expanded corpus must be 1.0");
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
