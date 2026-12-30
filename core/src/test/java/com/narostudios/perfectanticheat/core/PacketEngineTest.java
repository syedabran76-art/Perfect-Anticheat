package com.narostudios.perfectanticheat.core;

import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.api.PlayerProfileSnapshot;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;
import com.narostudios.perfectanticheat.core.replay.DebugSnapshot;
import com.narostudios.perfectanticheat.core.replay.PacketReplayRecorder;
import net.jqwik.api.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

class PacketEngineTest {

    @Test
    void legitimateSprintAndHighLatencyAndLowTpsDoNotFalseFlag() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        var state = engine.stateEngine().getOrCreate(player);
        state.registerPendingPing(1L, 0L);
        engine.process("LegitLag", new PacketFrame(player, PacketType.KEEP_ALIVE_ACK, 260_000_000L, 0, 0, 0, 0f, 0f, true, false, false, 0, 1L));

        EnvironmentContext lagEnv = new EnvironmentContext(false, false, false, false, false, false, 16.5);
        int falsePositives = 0;
        for (int tick = 1; tick <= 60; tick++) {
            PacketFrame frame = new PacketFrame(
                    player, PacketType.POSITION_LOOK, 300_000_000L + tick * 50_000_000L,
                    tick * 0.28, 64.0, 0.0, 90.0f, 0.0f,
                    true, false, false, 0.0, tick + 1L
            );
            falsePositives += engine.process("LegitLag", frame, lagEnv).size();
        }
        assertEquals(0, falsePositives, "Legitimate sprint under 260ms RTT / 16.5 TPS must produce 0 false positives");
    }

    @Test
    void impossibleSpeedFlagsAndEmitsViolationAboveThreshold() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        int alerts = 0;
        for (int tick = 1; tick <= 10; tick++) {
            PacketFrame frame = new PacketFrame(
                    player, PacketType.POSITION, tick * 50_000_000L,
                    tick * 4.5, 64.0, 0.0, 0.0f, 0.0f,
                    true, false, false, 0.0, tick
            );
            alerts += engine.process("SpeedHacker", frame).size();
        }
        assertTrue(alerts > 0, "Sustained 4.5 blocks/tick speed should emit ViolationEvent(s)");
    }

    @Test
    void autoClickerAndTimingAnomalyDetectBursts() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        for (int i = 1; i <= 8; i++) {
            engine.process("BurstClient", new PacketFrame(
                    player, PacketType.ATTACK_ENTITY, i * 10_000_000L,
                    0, 64, 0, 0f, 0f, true, false, false, 2.5, i
            ));
        }
        assertTrue(engine.violationEngine().currentVl(player, "Combat.AutoClicker") > 0.0);

        engine.process("TimerClient", new PacketFrame(player, PacketType.POSITION, 100_000_000L, 0, 64, 0, 0f, 0f, true, false, false, 0, 9L));
        engine.process("TimerClient", new PacketFrame(player, PacketType.POSITION, 101_000_000L, 0.2, 64, 0, 0f, 0f, true, false, false, 0, 10L));
        assertTrue(engine.violationEngine().currentVl(player, "Network.TimingAnomaly") > 0.0);
    }

    @Test
    void nanFrameDoesNotPoisonNextMovementEvaluation() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();

        engine.process("BypassTester", new PacketFrame(player, PacketType.POSITION, 50_000_000L, 0.0, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, 1L));
        engine.process("BypassTester", new PacketFrame(player, PacketType.POSITION, 100_000_000L, Double.NaN, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, 2L));
        engine.process("BypassTester", new PacketFrame(player, PacketType.POSITION, 150_000_000L, 8.0, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, 3L));

        assertTrue(engine.violationEngine().currentVl(player, "Network.ProtocolSequence") > 0.0);
        assertTrue(engine.violationEngine().currentVl(player, "Movement.Speed") > 0.0);
    }

    @Test
    void keepAliveNonceValidationBlocksSpoofedRttAndAcceptsValidNonce() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        var state = engine.stateEngine().getOrCreate(player);

        double initialRtt = state.latency().estimatedRttMs();
        engine.process("PingSpoofer", new PacketFrame(player, PacketType.KEEP_ALIVE_ACK, 500_000_000L, 0, 0, 0, 0f, 0f, true, false, false, 9999.0, 4242L));
        assertEquals(initialRtt, state.latency().estimatedRttMs(), 1e-6);

        state.registerPendingPing(777L, 1_000_000_000L);
        engine.process("LegitPing", new PacketFrame(player, PacketType.KEEP_ALIVE_ACK, 1_120_000_000L, 0, 0, 0, 0f, 0f, true, false, false, 0.0, 777L));
        assertNotEquals(initialRtt, state.latency().estimatedRttMs());
    }

    @Test
    void flyCombatActionConfigAndDebugSnapshotWorkEndToEnd() {
        Properties props = new Properties();
        props.setProperty("alertThreshold", "2.0");
        props.setProperty("disabledChecks", "PlayerAction.ScaffoldAndInventory");
        AnticheatConfig cfg = AnticheatConfig.fromProperties(props);
        assertFalse(cfg.isCheckEnabled("PlayerAction.ScaffoldAndInventory"));

        PacketEngine engine = new PacketEngine(cfg);
        UUID player = UUID.randomUUID();

        engine.process("Tester", new PacketFrame(player, PacketType.POSITION, 50_000_000L, 0.0, 64.0, 0.0, 0f, 0f, false, false, false, 0.0, 1L));
        engine.process("Tester", new PacketFrame(player, PacketType.POSITION, 100_000_000L, 0.0, 65.5, 0.0, 0f, 0f, false, false, false, 0.0, 2L));
        assertTrue(engine.violationEngine().currentVl(player, "Movement.Fly") > 0.0);

        engine.process("Tester", new PacketFrame(player, PacketType.ATTACK_ENTITY, 150_000_000L, 0.0, 65.5, 0.0, 0f, 0f, false, false, false, 4.8, 3L));
        assertTrue(engine.violationEngine().currentVl(player, "Combat.ReachAndAura") > 0.0);

        PlayerProfileSnapshot snap = engine.profileSnapshot(player, "Tester");
        String json = DebugSnapshot.toJson(snap, engine.violationEngine().recentAlerts());
        assertTrue(json.contains("\"playerName\": \"Tester\""));
        assertTrue(json.contains("\"frames\": ["));

        engine.stateEngine().remove(player);
        engine.violationEngine().remove(player);
        assertEquals(0.0, engine.violationEngine().currentVl(player, "Movement.Fly"));
    }

    @Test
    void concurrentMultiPlayerProcessingRemainsConsistent() throws Exception {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int p = 0; p < 8; p++) {
            final int idx = p;
            tasks.add(() -> {
                UUID id = UUID.randomUUID();
                int flags = 0;
                for (int t = 1; t <= 25; t++) {
                    flags += engine.process("P" + idx, new PacketFrame(
                            id, PacketType.POSITION, t * 50_000_000L,
                            t * 0.25, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, t
                    )).size();
                }
                engine.stateEngine().remove(id);
                engine.violationEngine().remove(id);
                return flags;
            });
        }
        List<Future<Integer>> results = pool.invokeAll(tasks);
        pool.shutdown();
        for (Future<Integer> r : results) {
            assertEquals(0, r.get());
        }
        assertEquals(0, engine.stateEngine().activePlayerCount());
    }

    @Test
    void replayRecorderWraparoundAndBounds() {
        assertThrows(IllegalArgumentException.class, () -> new PacketReplayRecorder(0));
        PacketReplayRecorder rec = new PacketReplayRecorder(3);
        UUID player = UUID.randomUUID();
        for (int i = 1; i <= 5; i++) {
            rec.record(new PacketFrame(player, PacketType.POSITION, i * 50_000_000L, i, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, i));
        }
        List<PacketFrame> trace = rec.snapshot();
        assertEquals(3, trace.size());
        assertEquals(3L, trace.get(0).sequenceId());
        assertEquals(5L, trace.get(2).sequenceId());
    }

    @Property
    void legitimateSlowWalkNeverFlagsSpeed(@ForAll("legitStep") double step) {
        Assume.that(step >= 0.0 && step <= 0.28);
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        engine.process("PropPlayer", new PacketFrame(player, PacketType.POSITION, 50_000_000L, 0.0, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, 1L));
        List<ViolationEvent> res = engine.process("PropPlayer", new PacketFrame(player, PacketType.POSITION, 100_000_000L, step, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, 2L));
        assertTrue(res.isEmpty());
    }

    @Provide
    Arbitrary<Double> legitStep() {
        return Arbitraries.doubles().between(0.0, 0.28);
    }

    @Test
    void legitimateIceSpeedAndKnockbackGraceDoNotFalseFlag() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        EnvironmentContext iceSpeedKbEnv = new EnvironmentContext(true, false, false, true, false, true, 20.0);

        int falsePositives = 0;
        for (int tick = 1; tick <= 30; tick++) {
            PacketFrame frame = new PacketFrame(
                    player, PacketType.POSITION_LOOK, tick * 50_000_000L,
                    tick * 2.1, 64.0, 0.0, 45.0f, 0.0f,
                    true, false, false, 0.0, tick
            );
            falsePositives += engine.process("IceSpeedKbPlayer", frame, iceSpeedKbEnv).size();
        }
        assertEquals(0, falsePositives, "Legitimate onIce + hasSpeedEffect + knockbackGrace movement must produce 0 false positives");
        assertEquals(0.0, engine.violationEngine().currentVl(player, "Movement.Speed"));
    }

    @Test
    void legitimateClimbableJumpBoostAndFallLandingDoNotFalseFlag() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID climber = UUID.randomUUID();
        EnvironmentContext climbJumpEnv = new EnvironmentContext(false, false, true, false, true, false, 20.0);

        int climbFalsePositives = 0;
        double climbY = 64.0;
        for (int tick = 1; tick <= 20; tick++) {
            climbY += (tick % 5 == 0) ? 0.55 : 0.12;
            PacketFrame frame = new PacketFrame(
                    climber, PacketType.POSITION_LOOK, tick * 50_000_000L,
                    0.0, climbY, 0.0, 0.0f, 0.0f,
                    false, false, false, 0.0, tick
            );
            climbFalsePositives += engine.process("ClimbJumpPlayer", frame, climbJumpEnv).size();
        }
        assertEquals(0, climbFalsePositives, "Legitimate onClimbable + hasJumpBoost vertical movement must produce 0 false positives");
        assertEquals(0.0, engine.violationEngine().currentVl(climber, "Movement.Fly"));
        assertEquals(0.0, engine.violationEngine().currentVl(climber, "Movement.NoFallJesus"));

        UUID faller = UUID.randomUUID();
        int fallFalsePositives = 0;
        long seq = 1L;
        double y = 74.0;
        double dy = 0.0;

        fallFalsePositives += engine.process("LegitFaller", new PacketFrame(
                faller, PacketType.POSITION, seq * 50_000_000L,
                0.0, y, 0.0, 0.0f, 0.0f, true, false, false, 0.0, seq++
        )).size();

        for (int tick = 1; tick <= 9; tick++) {
            dy = (dy - 0.08) * 0.98;
            y += dy;
            fallFalsePositives += engine.process("LegitFaller", new PacketFrame(
                    faller, PacketType.POSITION, seq * 50_000_000L,
                    0.0, y, 0.0, 0.0f, 0.0f, false, false, false, 0.0, seq++
            )).size();
        }

        // Legitimate landing tick (dy < -0.35 with onGround = true) followed by stationary ground tick
        dy = (dy - 0.08) * 0.98;
        y += dy;
        fallFalsePositives += engine.process("LegitFaller", new PacketFrame(
                faller, PacketType.POSITION, seq * 50_000_000L,
                0.0, y, 0.0, 0.0f, 0.0f, true, false, false, 0.0, seq++
        )).size();
        fallFalsePositives += engine.process("LegitFaller", new PacketFrame(
                faller, PacketType.POSITION, seq * 50_000_000L,
                0.0, y, 0.0, 0.0f, 0.0f, true, false, false, 0.0, seq
        )).size();

        assertEquals(0, fallFalsePositives, "Legitimate fall and ground landing must produce 0 false positives");
        assertEquals(0.0, engine.violationEngine().currentVl(faller, "Movement.Fly"));
        assertEquals(0.0, engine.violationEngine().currentVl(faller, "Movement.NoFallJesus"));
    }

    @Test
    void sustainedMidAirHoverFlagsFlyCheck() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();

        for (int tick = 1; tick <= 6; tick++) {
            engine.process("HoverClient", new PacketFrame(
                    player, PacketType.POSITION, tick * 50_000_000L,
                    tick * 0.15, 70.0, 0.0, 0.0f, 0.0f,
                    false, false, false, 0.0, tick
            ));
        }
        assertTrue(engine.violationEngine().currentVl(player, "Movement.Fly") > 0.0,
                "Sustained mid-air hover (hoverStreak >= 3) should flag Movement.Fly");
    }

    @Test
    void liquidSurfaceWalkAndMidAirSpoofedGroundFlagNoFallAndJesusCheck() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());

        UUID jesusPlayer = UUID.randomUUID();
        for (int tick = 1; tick <= 5; tick++) {
            engine.process("JesusClient", new PacketFrame(
                    jesusPlayer, PacketType.POSITION, tick * 50_000_000L,
                    tick * 0.30, 62.0, 0.0, 0.0f, 0.0f,
                    true, true, false, 0.0, tick
            ));
        }
        assertTrue(engine.violationEngine().currentVl(jesusPlayer, "Movement.NoFallJesus") > 0.0,
                "Liquid surface walk (liquidWalkTicks >= 3) should flag Movement.NoFallJesus");

        UUID noFallPlayer = UUID.randomUUID();
        long seq = 1L;
        double y = 80.0;
        for (int tick = 1; tick <= 5; tick++) {
            y -= 0.6;
            engine.process("NoFallClient", new PacketFrame(
                    noFallPlayer, PacketType.POSITION, seq * 50_000_000L,
                    0.0, y, 0.0, 0.0f, 0.0f,
                    false, false, false, 0.0, seq++
            ));
        }
        // Spoof onGround = true mid-air while continuing to fall
        y -= 0.6;
        engine.process("NoFallClient", new PacketFrame(
                noFallPlayer, PacketType.POSITION, seq * 50_000_000L,
                0.0, y, 0.0, 0.0f, 0.0f,
                true, false, false, 0.0, seq++
        ));
        y -= 0.6;
        engine.process("NoFallClient", new PacketFrame(
                noFallPlayer, PacketType.POSITION, seq * 50_000_000L,
                0.0, y, 0.0, 0.0f, 0.0f,
                true, false, false, 0.0, seq
        ));
        assertTrue(engine.violationEngine().currentVl(noFallPlayer, "Movement.NoFallJesus") > 0.0,
                "Mid-air spoofed onGround while falling should flag Movement.NoFallJesus");
    }

    @Test
    void aimAssistSyntheticConstantRotationFlagsCombatCheck() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();

        for (int tick = 1; tick <= 5; tick++) {
            engine.process("AimAssistClient", new PacketFrame(
                    player, PacketType.POSITION_LOOK, tick * 50_000_000L,
                    0.0, 64.0, 0.0, tick * 5.0f, 0.0f,
                    true, false, false, 0.0, tick
            ));
        }
        assertTrue(engine.violationEngine().currentVl(player, "Combat.ReachAndAura") > 0.0,
                "Synthetic constant rotation (constantRotStreak >= 2) should flag Combat.ReachAndAura");
    }
}
