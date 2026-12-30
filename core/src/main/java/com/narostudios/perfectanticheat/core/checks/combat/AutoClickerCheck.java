package com.narostudios.perfectanticheat.core.checks.combat;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Detects abnormal attack cadence / sub-20ms attack bursts (AutoClicker indicators) with 1.8 PvP awareness.
 */
public final class AutoClickerCheck implements Check {
    private final AnticheatConfig config;
    private final Map<UUID, AtomicInteger> legacyBurstCounts = new ConcurrentHashMap<>();

    public AutoClickerCheck(AnticheatConfig config) {
        this.config = config;
    }

    @Override
    public String name() {
        return "Combat.AutoClicker";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.COMBAT;
    }

    @Override
    public void removePlayer(UUID playerId) {
        if (playerId != null) {
            legacyBurstCounts.remove(playerId);
        }
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        return evaluate(current, previous, estimatedRttMs, EnvironmentContext.NORMAL);
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs, EnvironmentContext env) {
        if (previous == null || current.type() != PacketType.ATTACK_ENTITY || previous.type() != PacketType.ATTACK_ENTITY) {
            return CheckResult.PASS;
        }
        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        long dtMs = (current.timestampNanos() - previous.timestampNanos()) / 1_000_000L;
        int effectiveMaxCps = safeEnv.isLegacy18Client()
                ? Math.max(22, config.maxClicksPerSecond())
                : Math.max(1, config.maxClicksPerSecond());
        long minIntervalMs = Math.max(15L, 1000L / effectiveMaxCps);

        if (dtMs >= 0 && dtMs < minIntervalMs) {
            if (safeEnv.isLegacy18Client()) {
                int burst = legacyBurstCounts
                        .computeIfAbsent(current.playerId(), id -> new AtomicInteger(0))
                        .incrementAndGet();
                if (burst < 2) {
                    return CheckResult.PASS;
                }
            }
            return CheckResult.flag(0.80, 0.9, String.format("attack_interval_ms=%d min=%d", dtMs, minIntervalMs));
        }

        AtomicInteger counter = legacyBurstCounts.get(current.playerId());
        if (counter != null) {
            counter.set(0);
        }
        return CheckResult.PASS;
    }
}
