package com.narostudios.perfectanticheat.core;

import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;
import com.narostudios.perfectanticheat.core.replay.PacketReplayRecorder;
import net.jqwik.api.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PacketEngineTest {

    @Test
    void legitimateSprintDoesNotTriggerAlerts() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();

        for (int tick = 1; tick <= 40; tick++) {
            PacketFrame frame = new PacketFrame(
                    player, PacketType.POSITION_LOOK, tick * 50_000_000L,
                    tick * 0.28, 64.0, 0.0,
                    90.0f, 0.0f,
                    true, false, false, 0.0, tick
            );
            List<ViolationEvent> alerts = engine.process("LegitRunner", frame);
            assertTrue(alerts.isEmpty(), "Legit sprint should not flag at tick " + tick);
        }
    }

    @Test
    void impossibleSpeedFlagsAndEmitsViolationAboveThreshold() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        boolean alerted = false;

        for (int tick = 1; tick <= 10; tick++) {
            PacketFrame frame = new PacketFrame(
                    player, PacketType.POSITION, tick * 50_000_000L,
                    tick * 4.5, 64.0, 0.0,
                    0.0f, 0.0f,
                    true, false, false, 0.0, tick
            );
            if (!engine.process("SpeedHacker", frame).isEmpty()) {
                alerted = true;
            }
        }
        assertTrue(alerted, "Sustained 4.5 blocks/tick speed should emit a ViolationEvent");
    }

    @Test
    void nanFrameDoesNotPoisonNextMovementEvaluation() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();

        engine.process("BypassTester", new PacketFrame(player, PacketType.POSITION, 50_000_000L, 0.0, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, 1L));
        engine.process("BypassTester", new PacketFrame(player, PacketType.POSITION, 100_000_000L, Double.NaN, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, 2L));
        engine.process("BypassTester", new PacketFrame(player, PacketType.POSITION, 150_000_000L, 8.0, 64.0, 0.0, 0f, 0f, true, false, false, 0.0, 3L));

        assertTrue(engine.violationEngine().currentVl(player, "Network.ProtocolSequence") > 0.0);
        assertTrue(engine.violationEngine().currentVl(player, "Movement.Speed") > 0.0, "SpeedCheck must still flag after a NaN frame");
    }

    @Test
    void keepAliveNonceValidationBlocksSpoofedRttAndAcceptsValidNonce() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();
        var state = engine.stateEngine().getOrCreate(player);

        double initialRtt = state.latency().estimatedRttMs();
        // Unsolicited spoofed ACK must be ignored
        engine.process("PingSpoofer", new PacketFrame(player, PacketType.KEEP_ALIVE_ACK, 500_000_000L, 0, 0, 0, 0f, 0f, true, false, false, 9999.0, 4242L));
        assertEquals(initialRtt, state.latency().estimatedRttMs(), 1e-6);

        // Server-issued nonce with 120ms elapsed updates RTT
        state.registerPendingPing(777L, 1_000_000_000L);
        engine.process("LegitPing", new PacketFrame(player, PacketType.KEEP_ALIVE_ACK, 1_120_000_000L, 0, 0, 0, 0f, 0f, true, false, false, 0.0, 777L));
        assertNotEquals(initialRtt, state.latency().estimatedRttMs());
    }

    @Test
    void flyCombatActionAndDisconnectCleanupWorkCorrectly() {
        PacketEngine engine = new PacketEngine(AnticheatConfig.defaults());
        UUID player = UUID.randomUUID();

        // Mid-air upward boost -> FlyCheck
        engine.process("Tester", new PacketFrame(player, PacketType.POSITION, 50_000_000L, 0.0, 64.0, 0.0, 0f, 0f, false, false, false, 0.0, 1L));
        engine.process("Tester", new PacketFrame(player, PacketType.POSITION, 100_000_000L, 0.0, 65.5, 0.0, 0f, 0f, false, false, false, 0.0, 2L));
        assertTrue(engine.violationEngine().currentVl(player, "Movement.Fly") > 0.0);

        // Excessive reach -> CombatCheck
        engine.process("Tester", new PacketFrame(player, PacketType.ATTACK_ENTITY, 150_000_000L, 0.0, 65.5, 0.0, 0f, 0f, false, false, false, 4.8, 3L));
        assertTrue(engine.violationEngine().currentVl(player, "Combat.ReachAndAura") > 0.0);

        // Out-of-order sequence -> ProtocolSequenceCheck
        engine.process("Tester", new PacketFrame(player, PacketType.POSITION, 200_000_000L, 0.0, 65.5, 0.0, 0f, 0f, false, false, false, 0.0, 1L));
        assertTrue(engine.violationEngine().currentVl(player, "Network.ProtocolSequence") > 0.0);

        // Disconnect eviction
        engine.stateEngine().remove(player);
        engine.violationEngine().remove(player);
        assertEquals(0.0, engine.violationEngine().currentVl(player, "Movement.Fly"));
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
}
