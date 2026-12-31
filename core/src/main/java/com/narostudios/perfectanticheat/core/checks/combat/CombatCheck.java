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
 * Evaluates Reach, KillAura rotation snaps/oscillation, and AimAssist synthetic rotation anomalies
 * with RTT, TPS, and ViaVersion 1.8 hitbox compensation.
 */
public final class CombatCheck implements Check {
    private static final class CombatState {
        boolean hasPrevDyaw;
        float prevDyaw;
        float prevAttackSignedYaw;
        boolean hasPrevAttackYaw;
        int constantRotStreak;
        int zeroPitchTrackStreak;
        int borderlineReachBuffer;
        int killauraSnapStreak;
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
        CombatState state = states.computeIfAbsent(current.playerId(), id -> new CombatState());

        if (current.type() == PacketType.ATTACK_ENTITY) {
            double dist = current.targetDistance();
            if (!Double.isFinite(dist) || dist < 0.0) {
                return CheckResult.flag(0.95, 1.5, String.format("invalid_target_distance=%.3f", dist));
            }
            double rttGrace = Math.min(estimatedRttMs, config.maxLatencyCompensationMs()) * 0.0012;
            double legacyHitboxGrace = safeEnv.isLegacy18Client() ? 0.10 : 0.0;
            double tpsGrace = safeEnv.serverTps() < 18.0 ? (18.0 - safeEnv.serverTps()) * 0.02 : 0.0;
            double maxReach = config.maxReachBlocks() + rttGrace + legacyHitboxGrace + tpsGrace;

            if (dist > maxReach + 0.25) {
                return CheckResult.flag(0.92, 1.5, String.format("reach=%.3f max=%.3f", dist, maxReach));
            }
            synchronized (state) {
                if (dist > maxReach) {
                    state.borderlineReachBuffer++;
                    if (state.borderlineReachBuffer >= 2) {
                        return CheckResult.flag(0.84, 1.15, String.format("borderline_reach=%.3f max=%.3f streak=%d",
                                dist, maxReach, state.borderlineReachBuffer));
                    }
                } else {
                    state.borderlineReachBuffer = Math.max(0, state.borderlineReachBuffer - 1);
                }

                if (previous != null) {
                    float signedYaw = analyzer.signedYawDelta(current, previous);
                    float absYaw = Math.abs(signedYaw);
                    if (absYaw > 135.0f && dist > 2.2) {
                        state.killauraSnapStreak++;
                        state.prevAttackSignedYaw = signedYaw;
                        state.hasPrevAttackYaw = true;
                        if (state.killauraSnapStreak >= 2) {
                            return CheckResult.flag(0.80, 1.0,
                                    String.format("killaura_snap_yaw=%.1f streak=%d", absYaw, state.killauraSnapStreak));
                        }
                    } else {
                        state.killauraSnapStreak = Math.max(0, state.killauraSnapStreak - 1);
                    }
                    if (state.hasPrevAttackYaw
                            && Math.abs(state.prevAttackSignedYaw) > 90.0f
                            && absYaw > 90.0f
                            && Math.signum(signedYaw) != Math.signum(state.prevAttackSignedYaw)) {
                        state.prevAttackSignedYaw = signedYaw;
                        return CheckResult.flag(0.83, 1.1, String.format("killaura_snap_oscillation=%.1f", absYaw));
                    }
                    state.prevAttackSignedYaw = signedYaw;
                    state.hasPrevAttackYaw = true;
                }
            }
        }

        if (previous != null && (current.type() == PacketType.LOOK
                || current.type() == PacketType.POSITION_LOOK
                || current.type() == PacketType.ATTACK_ENTITY)) {
            float dyaw = analyzer.yawDelta(current, previous);
            float dpitch = analyzer.pitchDelta(current, previous);
            if (dyaw > 0.0f) {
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

                    if (analyzer.isZeroPitchTrack(dyaw, dpitch, current.pitch())) {
                        state.zeroPitchTrackStreak++;
                        if (state.zeroPitchTrackStreak >= 4) {
                            state.prevDyaw = dyaw;
                            state.hasPrevDyaw = true;
                            return CheckResult.flag(
                                    0.82,
                                    1.0,
                                    String.format("aimassist_pitch_lock_dyaw=%.2f streak=%d", dyaw, state.zeroPitchTrackStreak)
                            );
                        }
                    } else {
                        state.zeroPitchTrackStreak = 0;
                    }

                    state.prevDyaw = dyaw;
                    state.hasPrevDyaw = true;
                }
            }
        }

        return CheckResult.PASS;
    }
}
