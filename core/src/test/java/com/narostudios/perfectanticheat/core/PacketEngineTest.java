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

    @Test
    void legacy18ViaVersionClientDoesNotFalseFlagCombatOrTiming() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        EnvironmentContext legacy18Env = new EnvironmentContext(false, false, false, false, false, false, 20.0, 47);
        assertTrue(legacy18Env.isLegacy18Client());

        int falsePositives = 0;
        long timeNanos = 50_000_000L;
        long seq = 1L;

        // 1.8 PvP cadence (20 CPS = 50ms intervals, 1.5-3.20 reach) + single 30ms jitter burst
        for (int i = 0; i < 8; i++) {
            double reach = (i % 2 == 0) ? 1.5 : 3.20;
            timeNanos += (i == 4) ? 30_000_000L : 50_000_000L;
            falsePositives += engine.process("Legacy18PvPer", new PacketFrame(
                    player, PacketType.ATTACK_ENTITY, timeNanos,
                    0.0, 64.0, 0.0, 0.0f, 0.0f,
                    true, false, false, reach, seq++
            ), legacy18Env).size();
        }

        // Baseline movement frame followed by a 3-packet ViaVersion movement burst (<5ms intervals)
        timeNanos += 50_000_000L;
        falsePositives += engine.process("Legacy18PvPer", new PacketFrame(
                player, PacketType.POSITION, timeNanos,
                0.20, 64.0, 0.0, 0.0f, 0.0f,
                true, false, false, 0.0, seq++
        ), legacy18Env).size();

        for (int b = 1; b <= 3; b++) {
            timeNanos += 1_000_000L;
            falsePositives += engine.process("Legacy18PvPer", new PacketFrame(
                    player, PacketType.POSITION, timeNanos,
                    0.20 + b * 0.20, 64.0, 0.0, 0.0f, 0.0f,
                    true, false, false, 0.0, seq++
            ), legacy18Env).size();
        }

        assertEquals(0, falsePositives, "Legacy 1.8 ViaVersion client should produce 0 false positives");
        assertEquals(0.0, engine.violationEngine().currentVl(player, "Combat.AutoClicker"));
        assertEquals(0.0, engine.violationEngine().currentVl(player, "Combat.ReachAndAura"));
        assertEquals(0.0, engine.violationEngine().currentVl(player, "Network.TimingAnomaly"));
    }

    @Test
    void pre121ViaBackwardsClientTranslationGracePreventsSpeedFalsePositives() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        EnvironmentContext pre121Env = new EnvironmentContext(false, false, false, false, false, false, 20.0, 763);
        assertTrue(pre121Env.isPre121Client());
        assertFalse(pre121Env.isLegacy18Client());

        int falsePositives = 0;
        for (int tick = 1; tick <= 15; tick++) {
            // 0.75 b/t exceeds 0.72 base limit but is within +0.04 b/t translation grace (0.76)
            falsePositives += engine.process("ViaBackwards1201", new PacketFrame(
                    player, PacketType.POSITION, tick * 50_000_000L,
                    tick * 0.75, 64.0, 0.0, 0.0f, 0.0f,
                    true, false, false, 0.0, tick
            ), pre121Env).size();
        }

        assertEquals(0, falsePositives, "Pre-1.21 ViaBackwards client within +0.04 b/t translation grace should produce 0 false positives");
        assertEquals(0.0, engine.violationEngine().currentVl(player, "Movement.Speed"));
    }

    @Test
    void velocityCheckDetectsAntiKbAndRespectsLegitimateKnockback() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());

        UUID legit = UUID.randomUUID();
        long t = 50_000_000L;
        long seq = 1L;
        engine.process("LegitKb", new PacketFrame(legit, PacketType.POSITION, t, 0, 64, 0, 0f, 0f, true, false, false, 0, seq++));
        t += 50_000_000L;
        engine.process("LegitKb", new PacketFrame(legit, PacketType.SERVER_VELOCITY, t, 0.45, 0.36, 0.0, 0f, 0f, false, false, false, 0, seq++));
        for (int i = 1; i <= 5; i++) {
            t += 50_000_000L;
            engine.process("LegitKb", new PacketFrame(legit, PacketType.POSITION, t, i * 0.40, 64.0 + i * 0.25, 0, 0f, 0f, false, false, false, 0, seq++));
        }
        assertEquals(0.0, engine.violationEngine().currentVl(legit, "Combat.Velocity"));

        UUID antiKb = UUID.randomUUID();
        long kt = 50_000_000L;
        long kseq = 1L;
        engine.process("AntiKb", new PacketFrame(antiKb, PacketType.POSITION, kt, 0, 64, 0, 0f, 0f, true, false, false, 0, kseq++));
        for (int kb = 0; kb < 2; kb++) {
            kt += 50_000_000L;
            engine.process("AntiKb", new PacketFrame(antiKb, PacketType.SERVER_VELOCITY, kt, 0.50, 0.38, 0.0, 0f, 0f, false, false, false, 0, kseq++));
            for (int i = 0; i < 5; i++) {
                kt += 50_000_000L;
                engine.process("AntiKb", new PacketFrame(antiKb, PacketType.POSITION, kt, 0.0, 64.0, 0.0, 0f, 0f, true, false, false, 0, kseq++));
            }
        }
        assertTrue(engine.violationEngine().currentVl(antiKb, "Combat.Velocity") > 0.0,
                "Repeatedly ignoring SERVER_VELOCITY should flag Combat.Velocity");
    }

    @Test
    void criticalsCheckDetectsMicroHopAndAllowsLegitimateJumpCrit() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());

        UUID legit = UUID.randomUUID();
        long t = 50_000_000L;
        long seq = 1L;
        engine.process("LegitCrit", new PacketFrame(legit, PacketType.POSITION, t, 0, 64.0, 0, 0f, 0f, true, false, false, 0, seq++));
        t += 50_000_000L;
        engine.process("LegitCrit", new PacketFrame(legit, PacketType.POSITION, t, 0, 64.42, 0, 0f, 0f, false, false, false, 0, seq++));
        t += 50_000_000L;
        engine.process("LegitCrit", new PacketFrame(legit, PacketType.POSITION, t, 0, 64.34, 0, 0f, 0f, false, false, false, 0, seq++));
        t += 10_000_000L;
        engine.process("LegitCrit", new PacketFrame(legit, PacketType.ATTACK_ENTITY, t, 0, 64.34, 0, 0f, 0f, false, false, false, 2.5, seq++));
        assertEquals(0.0, engine.violationEngine().currentVl(legit, "Combat.Criticals"));

        UUID hacker = UUID.randomUUID();
        long ht = 50_000_000L;
        long hseq = 1L;
        for (int i = 0; i < 2; i++) {
            ht += 50_000_000L;
            engine.process("CritHacker", new PacketFrame(hacker, PacketType.POSITION, ht, 0, 64.0, 0, 0f, 0f, true, false, false, 0, hseq++));
            ht += 50_000_000L;
            engine.process("CritHacker", new PacketFrame(hacker, PacketType.POSITION, ht, 0, 64.0625, 0, 0f, 0f, false, false, false, 0, hseq++));
            ht += 50_000_000L;
            engine.process("CritHacker", new PacketFrame(hacker, PacketType.POSITION, ht, 0, 64.01, 0, 0f, 0f, false, false, false, 0, hseq++));
            ht += 10_000_000L;
            engine.process("CritHacker", new PacketFrame(hacker, PacketType.ATTACK_ENTITY, ht, 0, 64.01, 0, 0f, 0f, false, false, false, 2.5, hseq++));
        }
        assertTrue(engine.violationEngine().currentVl(hacker, "Combat.Criticals") > 0.0,
                "Repeated micro-hop packet criticals should flag Combat.Criticals");
    }

    @Test
    void fastPlaceFastBreakScaffoldAndRoboticAutoClickerFlag() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());

        UUID fastPlacer = UUID.randomUUID();
        long t = 50_000_000L;
        long seq = 1L;
        engine.process("FastPlacer", new PacketFrame(fastPlacer, PacketType.POSITION, t, 0, 64, 0, 0f, 0f, true, false, false, 0, seq++));
        for (int i = 0; i < 6; i++) {
            t += 15_000_000L;
            engine.process("FastPlacer", new PacketFrame(fastPlacer, PacketType.BLOCK_PLACE, t, 0, 64, 0, 0f, 0f, true, false, false, 0, seq++));
        }
        assertTrue(engine.violationEngine().currentVl(fastPlacer, "PlayerAction.ScaffoldAndInventory") > 0.0);

        UUID fastBreaker = UUID.randomUUID();
        long dt = 50_000_000L;
        long dseq = 1L;
        engine.process("FastBreaker", new PacketFrame(fastBreaker, PacketType.POSITION, dt, 0, 64, 0, 0f, 0f, true, false, false, 0, dseq++));
        for (int i = 0; i < 6; i++) {
            dt += 15_000_000L;
            engine.process("FastBreaker", new PacketFrame(fastBreaker, PacketType.BLOCK_DIG, dt, 0, 64, 0, 0f, 0f, true, false, false, 0, dseq++));
        }
        assertTrue(engine.violationEngine().currentVl(fastBreaker, "PlayerAction.ScaffoldAndInventory") > 0.0);

        UUID robot = UUID.randomUUID();
        long rt = 50_000_000L;
        for (int i = 1; i <= 12; i++) {
            rt += 75_000_000L;
            engine.process("RobotClicker", new PacketFrame(robot, PacketType.ATTACK_ENTITY, rt, 0, 64, 0, 0f, 0f, true, false, false, 2.5, i));
        }
        assertTrue(engine.violationEngine().currentVl(robot, "Combat.AutoClicker") > 0.0,
                "Constant 75ms click cadence (stddev=0) should flag Combat.AutoClicker");
    }

    @Test
    void slimeBounceDoesNotFalseFlagAndPerCheckConfigControlsSetbackAndPunishment() {
        Properties props = new Properties();
        props.setProperty("alertThreshold", "1.0");
        props.setProperty("checks.Combat.Velocity.enabled", "true");
        props.setProperty("checks.Combat.Velocity.experimental", "true");
        props.setProperty("checks.Combat.Velocity.setback", "true");
        props.setProperty("checks.Combat.Velocity.maxVl", "2.0");
        props.setProperty("checks.Movement.Speed.enabled", "true");
        props.setProperty("checks.Movement.Speed.experimental", "false");
        props.setProperty("checks.Movement.Speed.setback", "true");
        props.setProperty("checks.Movement.Speed.maxVl", "2.0");

        AnticheatConfig cfg = AnticheatConfig.fromProperties(props);
        PacketEngine engine = new PacketEngine(cfg);

        UUID slimePlayer = UUID.randomUUID();
        EnvironmentContext slimeEnv = new EnvironmentContext(false, true, false, false, false, false, 20.0);
        engine.process("SlimeBouncer", new PacketFrame(slimePlayer, PacketType.POSITION, 50_000_000L, 0, 64.0, 0, 0f, 0f, true, false, false, 0, 1L), slimeEnv);
        List<ViolationEvent> slimeAlerts = engine.process("SlimeBouncer", new PacketFrame(slimePlayer, PacketType.POSITION, 100_000_000L, 0, 64.60, 0, 0f, 0f, false, false, false, 0, 2L), slimeEnv);
        assertTrue(slimeAlerts.isEmpty(), "Legitimate slime bounce should not false flag FlyCheck");

        UUID speeder = UUID.randomUUID();
        List<ViolationEvent> speedEvents = new ArrayList<>();
        for (int tick = 1; tick <= 4; tick++) {
            speedEvents.addAll(engine.process("Speeder", new PacketFrame(
                    speeder, PacketType.POSITION, tick * 50_000_000L,
                    tick * 4.5, 64.0, 0.0, 0f, 0f, true, false, false, 0, tick
            )));
        }
        assertFalse(speedEvents.isEmpty());
        ViolationEvent last = speedEvents.get(speedEvents.size() - 1);
        assertTrue(last.shouldSetback());
        assertTrue(last.shouldPunish());
        assertEquals(2.0, last.maxVl(), 1e-6);

        UUID expPlayer = UUID.randomUUID();
        long t = 50_000_000L;
        long seq = 1L;
        List<ViolationEvent> velEvents = new ArrayList<>();
        engine.process("ExpVel", new PacketFrame(expPlayer, PacketType.POSITION, t, 0, 64, 0, 0f, 0f, true, false, false, 0, seq++));
        for (int kb = 0; kb < 3; kb++) {
            t += 50_000_000L;
            velEvents.addAll(engine.process("ExpVel", new PacketFrame(expPlayer, PacketType.SERVER_VELOCITY, t, 0.50, 0.38, 0.0, 0f, 0f, false, false, false, 0, seq++)));
            for (int i = 0; i < 5; i++) {
                t += 50_000_000L;
                velEvents.addAll(engine.process("ExpVel", new PacketFrame(expPlayer, PacketType.POSITION, t, 0.0, 64.0, 0.0, 0f, 0f, true, false, false, 0, seq++)));
            }
        }
        assertFalse(velEvents.isEmpty());
        ViolationEvent expLast = velEvents.get(velEvents.size() - 1);
        assertTrue(expLast.experimental());
        assertFalse(expLast.shouldSetback(), "Experimental check must suppress setbacks");
        assertFalse(expLast.shouldPunish(), "Experimental check must suppress punishments");
    }

    @Test
    void isolatedLegitimateMechanicsAndHighLatencyLowTpsSlimeDoNotFalseFlag() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());

        // 1. Ice only (sprint-jump on packed/blue ice)
        UUID icePlayer = UUID.randomUUID();
        EnvironmentContext iceEnv = new EnvironmentContext(true, false, false, false, false, false, 20.0);
        int iceFp = 0;
        for (int t = 1; t <= 20; t++) {
            iceFp += engine.process("IceOnly", new PacketFrame(
                    icePlayer, PacketType.POSITION, t * 50_000_000L,
                    t * 1.15, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, t
            ), iceEnv).size();
        }
        assertEquals(0, iceFp, "Isolated onIce movement must produce 0 false positives");

        // 2. Speed potion only (Speed II sprint)
        UUID speedPotPlayer = UUID.randomUUID();
        EnvironmentContext speedEnv = new EnvironmentContext(false, false, false, true, false, false, 20.0);
        int speedFp = 0;
        for (int t = 1; t <= 20; t++) {
            speedFp += engine.process("SpeedPotOnly", new PacketFrame(
                    speedPotPlayer, PacketType.POSITION, t * 50_000_000L,
                    t * 0.85, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, t
            ), speedEnv).size();
        }
        assertEquals(0, speedFp, "Isolated hasSpeedEffect movement must produce 0 false positives");

        // 3. Knockback grace only
        UUID kbPlayer = UUID.randomUUID();
        EnvironmentContext kbEnv = new EnvironmentContext(false, false, false, false, false, true, 20.0);
        int kbFp = 0;
        for (int t = 1; t <= 10; t++) {
            kbFp += engine.process("KbGraceOnly", new PacketFrame(
                    kbPlayer, PacketType.POSITION, t * 50_000_000L,
                    t * 1.10, 64.0, 0.0, 0f, 0f, false, false, false, 0.0, t
            ), kbEnv).size();
        }
        assertEquals(0, kbFp, "Isolated knockbackGrace movement must produce 0 false positives");

        // 4. Jump Boost only (higher initial jump dy without triggering Fly)
        UUID jumpPlayer = UUID.randomUUID();
        EnvironmentContext jumpEnv = new EnvironmentContext(false, false, false, false, true, false, 20.0);
        int jumpFp = 0;
        double[] jumpYs = {64.0, 64.62, 65.14, 65.56, 65.88, 66.08, 66.16, 66.12, 65.96, 65.68, 65.28, 64.76, 64.12, 64.0};
        for (int i = 0; i < jumpYs.length; i++) {
            boolean onGround = (i == 0 || i == jumpYs.length - 1);
            jumpFp += engine.process("JumpBoostOnly", new PacketFrame(
                    jumpPlayer, PacketType.POSITION, (i + 1L) * 50_000_000L,
                    0.0, jumpYs[i], 0.0, 0f, 0f, onGround, false, false, 0.0, i + 1L
            ), jumpEnv).size();
        }
        assertEquals(0, jumpFp, "Isolated hasJumpBoost jump arc must produce 0 false positives");

        // 5. High latency (280ms) + Low TPS (16.5) + Slime bounce
        UUID lagSlimePlayer = UUID.randomUUID();
        var lagState = engine.stateEngine().getOrCreate(lagSlimePlayer);
        lagState.registerPendingPing(1L, 0L);
        engine.process("LagSlime", new PacketFrame(lagSlimePlayer, PacketType.KEEP_ALIVE_ACK, 280_000_000L, 0, 0, 0, 0f, 0f, true, false, false, 0, 1L));
        EnvironmentContext lagSlimeEnv = new EnvironmentContext(false, true, false, false, false, false, 16.5);
        int lagSlimeFp = 0;
        lagSlimeFp += engine.process("LagSlime", new PacketFrame(
                lagSlimePlayer, PacketType.POSITION, 300_000_000L,
                0.0, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, 2L
        ), lagSlimeEnv).size();
        lagSlimeFp += engine.process("LagSlime", new PacketFrame(
                lagSlimePlayer, PacketType.POSITION, 350_000_000L,
                0.0, 64.65, 0.0, 0f, 0f, false, false, false, 0.0, 3L
        ), lagSlimeEnv).size();
        assertEquals(0, lagSlimeFp, "Slime bounce under 280ms RTT / 16.5 TPS must produce 0 false positives");
    }

    @Test
    void controlledReachAndTimerViolationsEmitViolationEvents() {
        Properties props = new Properties();
        props.setProperty("alertThreshold", "1.5");
        PacketEngine engine = new PacketEngine(AnticheatConfig.fromProperties(props));

        UUID reacher = UUID.randomUUID();
        List<ViolationEvent> reachEvents = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            reachEvents.addAll(engine.process("ReachClient", new PacketFrame(
                    reacher, PacketType.ATTACK_ENTITY, i * 150_000_000L,
                    0.0, 64.0, 0.0, 0f, 0f, true, false, false, 3.85, i
            )));
        }
        assertFalse(reachEvents.isEmpty(), "Sustained 3.85-block reach should emit ViolationEvent");
        assertTrue(reachEvents.stream().anyMatch(e -> "Combat.ReachAndAura".equals(e.checkName())));

        UUID timerPlayer = UUID.randomUUID();
        List<ViolationEvent> timerEvents = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            timerEvents.addAll(engine.process("TimerBurst", new PacketFrame(
                    timerPlayer, PacketType.POSITION, i * 2_000_000L,
                    i * 0.2, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, i
            )));
        }
        assertFalse(timerEvents.isEmpty(), "Sustained 2ms packet cadence (<5ms) should emit ViolationEvent");
        assertTrue(timerEvents.stream().anyMatch(e -> "Network.TimingAnomaly".equals(e.checkName())));
    }

    @Test
    void aimGcdLinearAimAndWideFovFlagCheatersWhileLegitMouseSensitivityPasses() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());

        // 1. Legitimate mouse sensitivity quantized pitch/yaw deltas during combat (gcd = 0.0432)
        UUID legit = UUID.randomUUID();
        float gcd = 0.0432f;
        long t = 50_000_000L;
        long seq = 1L;
        float yaw = 10.0f;
        float pitch = 5.0f;
        engine.process("LegitAim", new PacketFrame(legit, PacketType.ATTACK_ENTITY, t, 0, 64, 0, yaw, pitch, true, false, false, 2.5, seq++));
        int[] pitchMults = {3, 7, 5, 11, 4, 9, 6, 8};
        int[] yawMults = {4, 9, 6, 12, 5, 10, 7, 11};
        for (int i = 0; i < pitchMults.length; i++) {
            t += 50_000_000L;
            yaw += yawMults[i] * gcd;
            pitch += pitchMults[i] * gcd;
            engine.process("LegitAim", new PacketFrame(legit, PacketType.POSITION_LOOK, t, 0, 64, 0, yaw, pitch, true, false, false, 0.0, seq++));
        }
        assertEquals(0.0, engine.violationEngine().currentVl(legit, "Combat.AimAndGcd"),
                "Legitimate GCD-quantized mouse movement during combat must not flag Combat.AimAndGcd");

        // 2. AimGCD failure streak (non-quantized synthetic pitch deltas during combat)
        UUID gcdCheater = UUID.randomUUID();
        long gt = 50_000_000L;
        long gseq = 1L;
        float gyaw = 0.0f;
        float gpitch = 0.0f;
        engine.process("GcdCheater", new PacketFrame(gcdCheater, PacketType.ATTACK_ENTITY, gt, 0, 64, 0, gyaw, gpitch, true, false, false, 2.6, gseq++));
        float[] badPitchDeltas = {0.371928f, 0.519283f, 0.612347f, 0.428191f, 0.731829f, 0.291847f, 0.554321f, 0.387654f};
        for (int i = 0; i < badPitchDeltas.length; i++) {
            gt += 50_000_000L;
            gyaw += 2.13f + i * 0.37f;
            gpitch += badPitchDeltas[i];
            engine.process("GcdCheater", new PacketFrame(gcdCheater, PacketType.LOOK, gt, 0, 64, 0, gyaw, gpitch, true, false, false, 0.0, gseq++));
        }
        assertTrue(engine.violationEngine().currentVl(gcdCheater, "Combat.AimAndGcd") > 0.0,
                "Non-quantized aimbot pitch deltas during combat should flag Combat.AimAndGcd");

        // 3. Wide-angle / behind-back KillAura FOV (> 70 deg + latency grace)
        UUID fovCheater = UUID.randomUUID();
        engine.process("FovCheater", new PacketFrame(fovCheater, PacketType.POSITION_LOOK, 50_000_000L, 0, 64, 0, 0.0f, 0.0f, true, false, false, 0.0, 1L));
        engine.process("FovCheater", new PacketFrame(fovCheater, PacketType.ATTACK_ENTITY, 100_000_000L, 0, 64, 0, 150.0f, 0.0f, true, false, false, 2.7, 2L));
        assertTrue(engine.violationEngine().currentVl(fovCheater, "Combat.AimAndGcd") > 0.0,
                "Behind-back 150-degree KillAura attack should flag Combat.AimAndGcd");
    }

    @Test
    void attributeSwapAndMaceDmgFlagWhileLegitSwapAndWindChargeSmashPass() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());

        // 1. Legitimate weapon switch (> 100ms before attack, no rapid swap-back)
        UUID legitSwapper = UUID.randomUUID();
        long lt = 50_000_000L;
        long lseq = 1L;
        engine.process("LegitSwap", new PacketFrame(legitSwapper, PacketType.HELD_ITEM_SLOT, lt, 0, 64, 0, 0f, 0f, true, false, false, 0.0, lseq++));
        lt += 120_000_000L;
        engine.process("LegitSwap", new PacketFrame(legitSwapper, PacketType.ATTACK_ENTITY, lt, 0, 64, 0, 0f, 0f, true, false, false, 2.5, lseq++));
        lt += 150_000_000L;
        engine.process("LegitSwap", new PacketFrame(legitSwapper, PacketType.HELD_ITEM_SLOT, lt, 0, 64, 0, 0f, 0f, true, false, false, 0.0, lseq++));
        assertEquals(0.0, engine.violationEngine().currentVl(legitSwapper, "Combat.MaceAndSwap"),
                "Normal weapon switching must not flag Combat.MaceAndSwap");

        // 2. Legitimate Wind Charge + Mace smash (knockbackGrace + > 1.5 block fall distance)
        UUID windMacer = UUID.randomUUID();
        EnvironmentContext windChargeEnv = new EnvironmentContext(false, false, false, false, false, true, 20.0);
        long wt = 50_000_000L;
        long wseq = 1L;
        engine.process("WindMacer", new PacketFrame(windMacer, PacketType.POSITION, wt, 0, 72.0, 0, 0f, 0f, false, false, false, 0.0, wseq++), windChargeEnv);
        wt += 50_000_000L;
        engine.process("WindMacer", new PacketFrame(windMacer, PacketType.POSITION, wt, 0, 68.0, 0, 0f, 0f, false, false, false, 0.0, wseq++), windChargeEnv);
        wt += 10_000_000L;
        engine.process("WindMacer", new PacketFrame(windMacer, PacketType.ATTACK_ENTITY, wt, 0, 67.2, 0, 0f, 45f, false, false, false, 2.6, wseq++), windChargeEnv);
        assertEquals(0.0, engine.violationEngine().currentVl(windMacer, "Combat.MaceAndSwap"),
                "Legitimate Wind Charge Mace smash must not flag Combat.MaceAndSwap");

        // 3. AttributeSwap / AutoMaceSwap (< 30ms slot -> attack -> slot-back cycle)
        UUID swapCheater = UUID.randomUUID();
        long st = 50_000_000L;
        long sseq = 1L;
        for (int i = 0; i < 2; i++) {
            st += 100_000_000L;
            engine.process("SwapCheater", new PacketFrame(swapCheater, PacketType.HELD_ITEM_SLOT, st, 0, 64, 0, 0f, 0f, true, false, false, 0.0, sseq++));
            st += 8_000_000L;
            engine.process("SwapCheater", new PacketFrame(swapCheater, PacketType.ATTACK_ENTITY, st, 0, 64, 0, 0f, 0f, true, false, false, 2.5, sseq++));
            st += 8_000_000L;
            engine.process("SwapCheater", new PacketFrame(swapCheater, PacketType.HELD_ITEM_SLOT, st, 0, 64, 0, 0f, 0f, true, false, false, 0.0, sseq++));
        }
        assertTrue(engine.violationEngine().currentVl(swapCheater, "Combat.MaceAndSwap") > 0.0,
                "Repeated <30ms AttributeSwap cycles should flag Combat.MaceAndSwap");
    }

    @Test
    void blinkFakeLagBacktrackAndAutoTotemDetectWhileLegitPasses() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());

        // 1. Blink / FakeLag (> 450ms movement silence followed by >= 5 rapid packets in < 30ms with large displacement)
        UUID blinker = UUID.randomUUID();
        long bt = 50_000_000L;
        long bseq = 1L;
        engine.process("Blinker", new PacketFrame(blinker, PacketType.POSITION, bt, 0.0, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, bseq++));
        bt += 600_000_000L; // 600ms silence
        for (int i = 1; i <= 5; i++) {
            bt += 4_000_000L; // 4ms burst intervals
            engine.process("Blinker", new PacketFrame(blinker, PacketType.POSITION, bt, i * 0.6, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, bseq++));
        }
        assertTrue(engine.violationEngine().currentVl(blinker, "Network.FakeLagAndBlink") > 0.0,
                "Blink/FakeLag >450ms silence + 5-packet burst should flag Network.FakeLagAndBlink");

        // 2. Backtrack RTT jump during combat
        UUID backtracker = UUID.randomUUID();
        var btState = engine.stateEngine().getOrCreate(backtracker);
        long rt = 50_000_000L;
        long rseq = 1L;
        engine.process("Backtracker", new PacketFrame(backtracker, PacketType.ATTACK_ENTITY, rt, 0, 64, 0, 0f, 0f, true, false, false, 2.5, rseq++));
        // Simulate KeepAlive RTT spike from 50ms baseline -> 150ms+
        btState.registerPendingPing(9001L, rt);
        engine.process("Backtracker", new PacketFrame(backtracker, PacketType.KEEP_ALIVE_ACK, rt + 550_000_000L, 0, 64, 0, 0f, 0f, true, false, false, 0.0, 9001L));
        engine.process("Backtracker", new PacketFrame(backtracker, PacketType.ATTACK_ENTITY, rt + 600_000_000L, 0, 64, 0, 0f, 0f, true, false, false, 2.8, rseq++));
        assertTrue(engine.violationEngine().currentVl(backtracker, "Network.FakeLagAndBlink") > 0.0,
                "Attacking with anomalous RTT jump should flag Network.FakeLagAndBlink");

        // 3. AutoTotem sub-50ms offhand-swap cadence vs legitimate offhand swap
        UUID legitTotem = UUID.randomUUID();
        engine.process("LegitTotem", new PacketFrame(legitTotem, PacketType.OFFHAND_SWAP, 100_000_000L, 0, 64, 0, 0f, 0f, true, false, false, 0.0, 1L));
        engine.process("LegitTotem", new PacketFrame(legitTotem, PacketType.OFFHAND_SWAP, 250_000_000L, 0, 64, 0, 0f, 0f, true, false, false, 0.0, 2L));
        assertEquals(0.0, engine.violationEngine().currentVl(legitTotem, "PlayerAction.ScaffoldAndInventory"),
                "Normal 150ms offhand swap must not flag AutoTotem");

        UUID autoTotem = UUID.randomUUID();
        long at = 50_000_000L;
        for (long i = 1; i <= 4; i++) {
            at += 15_000_000L; // 15ms sub-50ms cadence
            engine.process("AutoTotemUser", new PacketFrame(autoTotem, PacketType.OFFHAND_SWAP, at, 0, 64, 0, 0f, 0f, true, false, false, 0.0, i));
        }
        assertTrue(engine.violationEngine().currentVl(autoTotem, "PlayerAction.ScaffoldAndInventory") > 0.0,
                "Sub-50ms offhand-swap cadence should flag PlayerAction.ScaffoldAndInventory");
    }

    @Test
    void p0JoinKeepAliveHugeSequenceIdDoesNotFalseFlagProtocolSequence() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        long t = 50_000_000L;

        int violations = 0;
        violations += engine.process("Joiner", new PacketFrame(
                player, PacketType.POSITION_LOOK, t, 0.0, 64.0, 0.0, 0.0f, 0.0f, true, false, false, 0.0, 1L
        )).size();

        t += 50_000_000L;
        violations += engine.process("Joiner", new PacketFrame(
                player, PacketType.KEEP_ALIVE_ACK, t, 0.0, 64.0, 0.0, 0.0f, 0.0f, true, false, false, 0.0, 1767179831000L
        )).size();

        t += 50_000_000L;
        violations += engine.process("Joiner", new PacketFrame(
                player, PacketType.PING_ACK, t, 0.0, 64.0, 0.0, 0.0f, 0.0f, true, false, false, 0.0, 1767179831001L
        )).size();

        for (int i = 2; i <= 10; i++) {
            t += 50_000_000L;
            violations += engine.process("Joiner", new PacketFrame(
                    player, PacketType.POSITION_LOOK, t, i * 0.25, 64.0, 0.0, 0.0f, 0.0f, true, false, false, 0.0, i
            )).size();
        }

        assertEquals(0, violations, "KEEP_ALIVE_ACK/PING_ACK with epoch-millis sequenceId must not poison ProtocolSequenceCheck");
        assertEquals(0.0, engine.violationEngine().currentVl(player, "Network.ProtocolSequence"));
    }

    @Test
    void p0JoinOrTeleportGraceSuppressesTeleportJumpFalsePositives() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        EnvironmentContext tpEnv = new EnvironmentContext(
                false, false, false, false, false, false, 20.0, EnvironmentContext.LATEST_PROTOCOL_VERSION, true, false
        );

        int violations = 0;
        violations += engine.process("Teleporter", new PacketFrame(
                player, PacketType.POSITION_LOOK, 50_000_000L, 0.0, 64.0, 0.0, 0.0f, 0.0f, true, false, false, 0.0, 1L
        )).size();

        // Large teleport jump + burst while joinOrTeleportGrace = true
        violations += engine.process("Teleporter", new PacketFrame(
                player, PacketType.POSITION_LOOK, 51_000_000L, 500.0, 120.0, -300.0, 90.0f, 0.0f, false, false, false, 0.0, 2L
        ), tpEnv).size();

        // Normal movement right after teleport should compare against new position with 0 violations
        violations += engine.process("Teleporter", new PacketFrame(
                player, PacketType.POSITION_LOOK, 101_000_000L, 500.2, 120.0, -300.0, 90.0f, 0.0f, true, false, false, 0.0, 3L
        )).size();

        assertEquals(0, violations, "joinOrTeleportGrace = true must suppress teleport jump false positives");
    }

    @Test
    void p0BedrockClientPitchEpsilonAndBurstPacketsDoNotFalseFlag() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        EnvironmentContext bedrockEnv = new EnvironmentContext(
                false, false, false, false, false, false, 20.0, EnvironmentContext.LATEST_PROTOCOL_VERSION, false, true
        );

        int violations = 0;
        long t = 50_000_000L;
        long seq = 1L;
        violations += engine.process("BedrockPlayer", new PacketFrame(
                player, PacketType.POSITION_LOOK, t, 0.0, 64.0, 0.0, 0.0f, -90.0001f, true, false, false, 0.0, seq++
        ), bedrockEnv).size();

        // Bedrock/Geyser packet bundling burst (6 packets at 1ms intervals)
        for (int i = 1; i <= 6; i++) {
            t += 1_000_000L;
            violations += engine.process("BedrockPlayer", new PacketFrame(
                    player, PacketType.POSITION_LOOK, t, i * 0.20, 64.0, 0.0, 0.0f, -90.0001f, true, false, false, 0.0, seq++
            ), bedrockEnv).size();
        }

        assertEquals(0, violations,
                "Bedrock client with pitch -90.0001f and burst packets must produce 0 violations: " + engine.violationEngine().recentAlerts());
        assertEquals(0.0, engine.violationEngine().currentVl(player, "Network.ProtocolSequence"));
        assertEquals(0.0, engine.violationEngine().currentVl(player, "Network.TimingAnomaly"));
    }

    @Test
    void p0UseItemLookingStraightUpDoesNotFalseFlagPlayerAction() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();

        int violations = 0;
        violations += engine.process("TridentPlayer", new PacketFrame(
                player, PacketType.POSITION_LOOK, 50_000_000L, 0.0, 64.0, 0.0, 0.0f, -90.0f, false, false, false, 0.0, 1L
        )).size();
        violations += engine.process("TridentPlayer", new PacketFrame(
                player, PacketType.USE_ITEM, 100_000_000L, 0.0, 64.0, 0.0, 0.0f, -90.0f, false, false, false, 0.0, 2L
        )).size();

        assertEquals(0, violations, "USE_ITEM while looking straight up (pitch = -90f) must produce 0 violations");
        assertEquals(0.0, engine.violationEngine().currentVl(player, "PlayerAction.ScaffoldAndInventory"));
    }

    @Test
    void evidenceCorrelatorDeduplicatesBurstsAndRewardsIndependentSignals() {
        var correlator = new com.narostudios.perfectanticheat.core.violation.EvidenceCorrelator();
        UUID player = UUID.randomUUID();
        var raw = com.narostudios.perfectanticheat.api.CheckResult.flag(0.75, 1.0, "test_signal");

        var first = correlator.correlate(
                player, "Movement.Speed", com.narostudios.perfectanticheat.api.CheckCategory.MOVEMENT,
                raw, 30.0, 5.0, EnvironmentContext.NORMAL, 0.70, 1_000_000_000L
        );
        assertTrue(first.flagged());
        assertEquals(1.0, first.severity(), 1e-6);

        // Dependent duplicate burst (<20ms) from same check must be dampened (0.35x severity)
        var burstDup = correlator.correlate(
                player, "Movement.Speed", com.narostudios.perfectanticheat.api.CheckCategory.MOVEMENT,
                raw, 30.0, 5.0, EnvironmentContext.NORMAL, 0.70, 1_005_000_000L
        );
        assertTrue(burstDup.flagged());
        assertTrue(burstDup.severity() < 0.40, "Burst duplicate must be dampened: " + burstDup.severity());

        // Independent signal from a different category within 15s boosts confidence slightly (+0.04)
        var independent = correlator.correlate(
                player, "Combat.ReachAndAura", com.narostudios.perfectanticheat.api.CheckCategory.COMBAT,
                raw, 30.0, 5.0, EnvironmentContext.NORMAL, 0.70, 2_000_000_000L
        );
        assertTrue(independent.flagged());
        assertTrue(independent.confidence() > 0.77 && independent.confidence() <= 0.83,
                "Independent multi-family signal should boost confidence via exponential decay: " + independent.confidence());
        assertTrue(independent.evidence().contains("indep=+"), "Evidence must explain independent boost");

        // Eviction clears window
        correlator.removePlayer(player);
        var afterClear = correlator.correlate(
                player, "Combat.ReachAndAura", com.narostudios.perfectanticheat.api.CheckCategory.COMBAT,
                raw, 30.0, 5.0, EnvironmentContext.NORMAL, 0.70, 2_100_000_000L
        );
        assertEquals(0.75, afterClear.confidence(), 1e-6);
    }

    @Test
    void protocolSequenceIgnoresInternalReorderingDelaysDuplicatesAndDetectsMalformedPackets() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        EnvironmentContext via1204 = new EnvironmentContext(
                false, false, false, false, false, false, 18.5, 765, false, false
        );

        // Reordered synthetic sequenceIds, decreasing timestamps, duplicates, and ViaVersion translated bursts
        long[] seqs = {100L, 5L, 5L, 999_999_999L, 12L, 12L, 8L};
        long[] times = {500_000_000L, 100_000_000L, 100_000_000L, 800_000_000L, 200_000_000L, 200_000_000L, 250_000_000L};
        for (int i = 0; i < seqs.length; i++) {
            engine.process("ModdedViaPlayer", new PacketFrame(
                    player, PacketType.POSITION_LOOK, times[i],
                    i * 0.2, 64.0, 0.0, 45.0f, 10.0f,
                    true, false, false, 0.0, seqs[i]
            ), via1204);
        }
        assertEquals(0.0, engine.violationEngine().currentVl(player, "Network.ProtocolSequence"),
                "Reordered synthetic IDs, duplicates, and delayed frames must never flag Network.ProtocolSequence");

        // Genuinely malformed pitch (>90.05) and NaN coordinates must still be detected (but marked experimental/non-punish)
        for (int i = 0; i < 4; i++) {
            engine.process("ModdedViaPlayer", new PacketFrame(
                    player, PacketType.POSITION_LOOK, 900_000_000L + i * 50_000_000L,
                    0.0, 64.0, 0.0, 45.0f, 125.0f,
                    true, false, false, 0.0, 200L + i
            ), via1204);
        }
        assertTrue(engine.violationEngine().currentVl(player, "Network.ProtocolSequence") > 0.0,
                "Genuinely invalid pitch (125.0f) must still be detected by Network.ProtocolSequence");
    }
}
