package com.narostudios.perfectanticheat.core.checks.combat;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.combat.CombatAnalyzer;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Evaluates Reach, KillAura rotation snaps, and AimAssist synthetic rotation anomalies with RTT compensation.
 */
public final class CombatCheck implements Check {
    private static final class CombatState {
        boolean hasPrevDyaw;
        float prevDyaw;
        int constantRotStreak;
    }

    private final AnticheatConfig config;
    private final CombatAnalyzer analyzer = new CombatAnalyzer();
    private final Map<UUID, CombatState> states = new ConcurrentHashMap<>();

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
    public void removePlayer(UUID playerId) {
        if (playerId != null) {
            states.remove(playerId);
        }
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        return evaluate(current, previous, estimatedRttMs, EnvironmentContext.NORMAL);
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs, EnvironmentContext env) {
        if (!analyzer.isValidPitch(current.pitch())) {
            return CheckResult.flag(1.0, 2.0, String.format("invalid_pitch=%.2f", current.pitch()));
        }

        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;

        if (current.type() == PacketType.ATTACK_ENTITY) {
            double rttGrace = Math.min(estimatedRttMs, config.maxLatencyCompensationMs()) * 0.0012;
            double legacyHitboxGrace = safeEnv.isLegacy18Client() ? 0.10 : 0.0;
            double maxReach = config.maxReachBlocks() + rttGrace + legacyHitboxGrace;
            if (current.targetDistance() > maxReach) {
                return CheckResult.flag(0.90, 1.5, String.format("reach=%.3f max=%.3f", current.targetDistance(), maxReach));
            }
            if (previous != null && analyzer.yawDelta(current, previous) > 135.0f && current.targetDistance() > 2.2) {
                return CheckResult.flag(0.75, 0.9, String.format("killaura_snap_yaw=%.1f", analyzer.yawDelta(current, previous)));
            }
        }

        if (previous != null && (current.type() == PacketType.LOOK
                || current.type() == PacketType.POSITION_LOOK
                || current.type() == PacketType.ATTACK_ENTITY)) {
            float dyaw = analyzer.yawDelta(current, previous);
            float dpitch = analyzer.pitchDelta(current, previous);
            if (dyaw > 0.0f) {
                CombatState state = states.computeIfAbsent(current.playerId(), id -> new CombatState());
                synchronized (state) {
                    if (state.hasPrevDyaw && analyzer.isSyntheticConstantRotation(dyaw, dpitch, state.prevDyaw)) {
                        state.constantRotStreak++;
                        if (state.constantRotStreak >= 2) {
                            state.prevDyaw = dyaw;
                            return CheckResult.flag(
                                    0.85,
                                    1.1,
                                    String.format("aimassist_constant_rot_dyaw=%.4f streak=%d", dyaw, state.constantRotStreak)
                            );
                        }
                    } else {
                        state.constantRotStreak = 0;
                    }
                    state.prevDyaw = dyaw;
                    state.hasPrevDyaw = true;
                }
            }
        }

        return CheckResult.PASS;
    }
}
