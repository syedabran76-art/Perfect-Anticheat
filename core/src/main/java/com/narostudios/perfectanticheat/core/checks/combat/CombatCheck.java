package com.narostudios.perfectanticheat.core.checks.combat;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.combat.CombatAnalyzer;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;

/**
 * Evaluates Reach, KillAura rotation snaps, and AimAssist pitch anomalies with RTT compensation.
 */
public final class CombatCheck implements Check {
    private final AnticheatConfig config;
    private final CombatAnalyzer analyzer = new CombatAnalyzer();

    public CombatCheck(AnticheatConfig config) {
        this.config = config;
    }

    @Override
    public String name() {
        return "Combat.ReachAndAura";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.COMBAT;
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        if (!analyzer.isValidPitch(current.pitch())) {
            return CheckResult.flag(1.0, 2.0, String.format("invalid_pitch=%.2f", current.pitch()));
        }
        if (current.type() != PacketType.ATTACK_ENTITY) {
            return CheckResult.PASS;
        }
        double rttGrace = Math.min(estimatedRttMs, config.maxLatencyCompensationMs()) * 0.0012;
        double maxReach = config.maxReachBlocks() + rttGrace;
        if (current.targetDistance() > maxReach) {
            return CheckResult.flag(0.90, 1.5, String.format("reach=%.3f max=%.3f", current.targetDistance(), maxReach));
        }
        if (previous != null && analyzer.yawDelta(current, previous) > 135.0f && current.targetDistance() > 2.2) {
            return CheckResult.flag(0.75, 0.9, String.format("killaura_snap_yaw=%.1f", analyzer.yawDelta(current, previous)));
        }
        return CheckResult.PASS;
    }
}
