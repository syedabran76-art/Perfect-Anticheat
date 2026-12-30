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
    private long seq;

    @Setup
    public void setup() {
        engine = new PacketEngine(AnticheatConfig.defaults());
        playerId = UUID.randomUUID();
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
}
