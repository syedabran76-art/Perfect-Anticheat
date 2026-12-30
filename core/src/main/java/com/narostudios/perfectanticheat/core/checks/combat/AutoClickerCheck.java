package com.narostudios.perfectanticheat.core.checks.combat;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;

/**
 * Detects abnormal attack cadence / sub-20ms attack bursts (AutoClicker indicators).
 */
public final class AutoClickerCheck implements Check {
    private final AnticheatConfig config;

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
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        if (previous == null || current.type() != PacketType.ATTACK_ENTITY || previous.type() != PacketType.ATTACK_ENTITY) {
            return CheckResult.PASS;
        }
        long dtMs = (current.timestampNanos() - previous.timestampNanos()) / 1_000_000L;
        long minIntervalMs = Math.max(15L, 1000L / Math.max(1, config.maxClicksPerSecond()));
        if (dtMs >= 0 && dtMs < minIntervalMs) {
            return CheckResult.flag(0.80, 0.9, String.format("attack_interval_ms=%d min=%d", dtMs, minIntervalMs));
        }
        return CheckResult.PASS;
    }
}
