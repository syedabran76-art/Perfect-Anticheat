package com.narostudios.perfectanticheat.core.checks.network;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Detects sustained client-side timer acceleration (excessive movement frames in < 5ms intervals),
 * with packet-bundling burst tolerance for ViaVersion/ViaBackwards translated clients.
 */
public final class TimingAnomalyCheck implements Check {
    private final Map<UUID, AtomicInteger> translatedBurstCounts = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "Network.TimingAnomaly";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.NETWORK;
    }

    @Override
    public void removePlayer(UUID playerId) {
        if (playerId != null) {
            translatedBurstCounts.remove(playerId);
        }
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        return evaluate(current, previous, estimatedRttMs, EnvironmentContext.NORMAL);
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs, EnvironmentContext env) {
        if (previous == null) {
            return CheckResult.PASS;
        }
        if (current.type() != PacketType.POSITION && current.type() != PacketType.POSITION_LOOK) {
            return CheckResult.PASS;
        }
        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        if (safeEnv.joinOrTeleportGrace()) {
            AtomicInteger counter = translatedBurstCounts.get(current.playerId());
            if (counter != null) {
                counter.set(0);
            }
            return CheckResult.PASS;
        }
        long dtNanos = current.timestampNanos() - previous.timestampNanos();
        if (dtNanos >= 0 && dtNanos < 5_000_000L && estimatedRttMs < 150.0) {
            if (safeEnv.bedrockClient() || safeEnv.isLegacy18Client() || safeEnv.isPre121Client()) {
                int maxBurst = safeEnv.bedrockClient() ? 10 : 4;
                int burst = translatedBurstCounts
                        .computeIfAbsent(current.playerId(), id -> new AtomicInteger(0))
                        .incrementAndGet();
                if (burst < maxBurst) {
                    return CheckResult.PASS;
                }
            }
            return CheckResult.flag(0.76, 0.75, String.format("rapid_movement_dt_ms=%.2f", dtNanos / 1_000_000.0));
        }
        AtomicInteger counter = translatedBurstCounts.get(current.playerId());
        if (counter != null) {
            counter.set(0);
        }
        return CheckResult.PASS;
    }
}
