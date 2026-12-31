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
 * Evaluates mouse GCD / sensitivity quantization, constant-speed linear aimbot smoothing,
 * and wide-angle / behind-back KillAura FOV anomalies during combat.
 */
public final class AimAnalysisCheck implements Check {
    private static final long COMBAT_WINDOW_NANOS = 2_000_000_000L;
    private static final double MIN_LEGIT_GCD = 0.0015;

    private static final class AimState {
        boolean hasPrevRot;
        float prevYaw;
        float prevPitch;
        boolean hasPrevDeltas;
        float prevDyaw;
        float prevDpitch;
        long lastAttackNanos;
        int gcdFailStreak;
        int linearAimStreak;
        int wideFovStreak;
    }

    private final AnticheatConfig config;
    private final CombatAnalyzer analyzer = new CombatAnalyzer();
    private final Map<UUID, AimState> states = new ConcurrentHashMap<>();

    public AimAnalysisCheck(AnticheatConfig config) {
        this.config = config;
    }

    @Override
    public String name() {
        return "Combat.AimAndGcd";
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
        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        AimState state = states.computeIfAbsent(current.playerId(), id -> new AimState());

        synchronized (state) {
            if (current.type() == PacketType.ATTACK_ENTITY) {
                state.lastAttackNanos = current.timestampNanos();
                if (previous != null && current.targetDistance() > 1.5) {
                    float yawDelta = analyzer.yawDelta(current, previous);
                    double rttGrace = Math.min(estimatedRttMs, config.maxLatencyCompensationMs()) * 0.10;
                    double tpsGrace = safeEnv.serverTps() < 18.0 ? (18.0 - safeEnv.serverTps()) * 4.0 : 0.0;
                    double maxAllowedFov = 70.0 + rttGrace + tpsGrace;
                    if (yawDelta > maxAllowedFov) {
                        state.wideFovStreak++;
                        if (yawDelta > maxAllowedFov + 50.0 || state.wideFovStreak >= 2) {
                            return CheckResult.flag(
                                    0.86,
                                    1.15,
                                    String.format("killaura_fov_angle=%.1f max=%.1f streak=%d",
                                            yawDelta, maxAllowedFov, state.wideFovStreak)
                            );
                        }
                    } else {
                        state.wideFovStreak = Math.max(0, state.wideFovStreak - 1);
                    }
                }
                return CheckResult.PASS;
            }

            if (current.type() == PacketType.LOOK || current.type() == PacketType.POSITION_LOOK) {
                if (!state.hasPrevRot) {
                    state.prevYaw = current.yaw();
                    state.prevPitch = current.pitch();
                    state.hasPrevRot = true;
                    return CheckResult.PASS;
                }

                float dyaw = Math.abs(wrapAngle180(current.yaw() - state.prevYaw));
                float dpitch = Math.abs(current.pitch() - state.prevPitch);
                state.prevYaw = current.yaw();
                state.prevPitch = current.pitch();

                long combatDt = current.timestampNanos() - state.lastAttackNanos;
                boolean inCombat = state.lastAttackNanos > 0L
                        && combatDt >= 0L
                        && combatDt <= COMBAT_WINDOW_NANOS;

                if (inCombat && state.hasPrevDeltas) {
                    // 1. Mouse GCD / sensitivity quantization check on pitch deltas
                    if (dpitch > 0.05f && dpitch < 25.0f
                            && state.prevDpitch > 0.05f && state.prevDpitch < 25.0f
                            && Math.abs(current.pitch()) < 89.5f) {
                        double gcd = floatGcd(dpitch, state.prevDpitch);
                        if (gcd < MIN_LEGIT_GCD) {
                            state.gcdFailStreak++;
                            if (state.gcdFailStreak >= 4) {
                                state.prevDyaw = dyaw;
                                state.prevDpitch = dpitch;
                                return CheckResult.flag(
                                        0.88,
                                        1.2,
                                        String.format("aim_gcd_fail gcd=%.6f dpitch=%.4f streak=%d",
                                                gcd, dpitch, state.gcdFailStreak)
                                );
                            }
                        } else {
                            state.gcdFailStreak = Math.max(0, state.gcdFailStreak - 1);
                        }
                    }

                    // 2. Constant-speed linear aimbot smoothing check
                    if (dyaw > 1.5f
                            && Math.abs(dyaw - state.prevDyaw) < 0.005f
                            && Math.abs(dpitch - state.prevDpitch) < 0.005f) {
                        state.linearAimStreak++;
                        if (state.linearAimStreak >= 4) {
                            state.prevDyaw = dyaw;
                            state.prevDpitch = dpitch;
                            return CheckResult.flag(
                                    0.86,
                                    1.1,
                                    String.format("aim_linear_constant dyaw=%.4f dpitch=%.4f streak=%d",
                                            dyaw, dpitch, state.linearAimStreak)
                            );
                        }
                    } else if (dyaw > 0.0f) {
                        state.linearAimStreak = 0;
                    }
                }

                state.prevDyaw = dyaw;
                state.prevDpitch = dpitch;
                state.hasPrevDeltas = true;
            }

            return CheckResult.PASS;
        }
    }

    static double floatGcd(double a, double b) {
        if (a < b) {
            double tmp = a;
            a = b;
            b = tmp;
        }
        int iters = 0;
        while (b > 1e-4 && iters++ < 32) {
            a = a - Math.floor(a / b) * b;
            if (a < 1e-4) {
                return b;
            }
            double tmp = a;
            a = b;
            b = tmp;
        }
        return a;
    }

    private static float wrapAngle180(float angle) {
        float wrapped = angle % 360.0f;
        if (wrapped > 180.0f) {
            wrapped -= 360.0f;
        } else if (wrapped < -180.0f) {
            wrapped += 360.0f;
        }
        return wrapped;
    }
}
