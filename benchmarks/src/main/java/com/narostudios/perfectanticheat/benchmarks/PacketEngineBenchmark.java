package com.narostudios.perfectanticheat.benchmarks;

import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.PacketEngine;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
@Warmup(iterations = 2, time = 1)
@Measurement(iterations = 3, time = 1)
@Fork(1)
public class PacketEngineBenchmark {
    private PacketEngine engine;
    private UUID playerId;
    private UUID[] multiPlayers;
    private int multiIdx;
    private long seq;

    @Setup
    public void setup() {
        engine = new PacketEngine(AnticheatConfig.defaults());
        playerId = UUID.randomUUID();
        multiPlayers = new UUID[100];
        for (int i = 0; i < multiPlayers.length; i++) {
            multiPlayers[i] = UUID.randomUUID();
        }
        multiIdx = 0;
        seq = 1L;
    }

    @Benchmark
    public void processLegitMovementPacket(Blackhole bh) {
        PacketFrame frame = new PacketFrame(
                playerId,
                PacketType.POSITION_LOOK,
                seq * 50_000_000L,
                seq * 0.25, 64.0, 0.0,
                90.0f, 0.0f,
                true, false, false,
                0.0,
                seq++
        );
        bh.consume(engine.process("BenchmarkPlayer", frame));
    }

    @Benchmark
    public void processLegitCombatAndRotation(Blackhole bh) {
        long t = seq * 50_000_000L;
        PacketFrame look = new PacketFrame(
                playerId, PacketType.LOOK, t,
                0.0, 64.0, 0.0, 45.0f + (seq % 10) * 0.15f, 0.0f,
                true, false, false, 0.0, seq++
        );
        bh.consume(engine.process("BenchmarkCombat", look));
        PacketFrame atk = new PacketFrame(
                playerId, PacketType.ATTACK_ENTITY, t + 10_000_000L,
                0.0, 64.0, 0.0, 45.0f + (seq % 10) * 0.15f, 0.0f,
                true, false, false, 2.75, seq++
        );
        bh.consume(engine.process("BenchmarkCombat", atk));
    }

    @Benchmark
    public void processMultiPlayer100Players(Blackhole bh) {
        UUID id = multiPlayers[multiIdx];
        multiIdx = (multiIdx + 1) % multiPlayers.length;
        PacketFrame frame = new PacketFrame(
                id,
                PacketType.POSITION_LOOK,
                seq * 50_000_000L,
                (seq % 1000) * 0.22, 64.0, 0.0,
                90.0f, 0.0f,
                true, false, false,
                0.0,
                seq++
        );
        bh.consume(engine.process("LoadPlayer", frame));
    }
}
