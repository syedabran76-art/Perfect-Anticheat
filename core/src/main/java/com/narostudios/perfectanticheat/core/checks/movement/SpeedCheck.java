package com.narostudios.perfectanticheat.core.checks.movement;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;
import com.narostudios.perfectanticheat.core.physics.MovementPredictor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects horizontal movement exceeding vanilla sprint-jump envelope and sustained mid-air strafe acceleration
 * with environment (ice, slime, speed, knockback, TPS, ViaVersion) and latency compensation.
 */
public final class SpeedCheck implements Check {
    private static final class SpeedState {
        boolean hasPrevDist;
        double prevDist;
        int airStrafeStreak;

        void resetStrafe() {
            airStrafeStreak = 0;
        }
    }

    private final AnticheatConfig config;
    private final MovementPredictor predictor = new MovementPredictor();
    private final Map<UUID, SpeedState> states = new ConcurrentHashMap<>();

    public SpeedCheck(AnticheatConfig config) {
        this.config = config;
    }

    @Override
    public String name() {
        return "Movement.Speed";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.MOVEMENT;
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
        if (previous == null || current.gliding()) {
            return CheckResult.PASS;
        }
        if (current.type() != PacketType.POSITION && current.type() != PacketType.POSITION_LOOK) {
            return CheckResult.PASS;
        }
        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        if (safeEnv.joinOrTeleportGrace()) {
            SpeedState state = states.computeIfAbsent(current.playerId(), id -> new SpeedState());
            synchronized (state) {
                state.resetStrafe();
                state.hasPrevDist = false;
                state.prevDist = 0.0;
            }
            return CheckResult.PASS;
        }
        double dist = predictor.horizontalDistance(current, previous);
        double limit = predictor.maxHorizontalEnvelope(
                config.maxHorizontalSpeedPerTick(),
                safeEnv,
                estimatedRttMs,
                config.maxLatencyCompensationMs()
        );
        if (dist > limit) {
            double ratio = dist / limit;
            double confidence = Math.min(0.99, 0.6 + (ratio - 1.0) * 0.5);
            return CheckResult.flag(confidence, 1.25, String.format("xz=%.3f limit=%.3f", dist, limit));
        }

        SpeedState state = states.computeIfAbsent(current.playerId(), id -> new SpeedState());
        synchronized (state) {
            if (current.onGround()
                    || previous.onGround()
                    || current.inLiquid()
                    || safeEnv.onIce()
                    || safeEnv.onSlime()
                    || safeEnv.hasSpeedEffect()
                    || safeEnv.knockbackGrace()) {
                state.resetStrafe();
                state.prevDist = dist;
                state.hasPrevDist = true;
                return CheckResult.PASS;
            }

            if (state.hasPrevDist && dist > 0.36 && (dist - state.prevDist) > 0.09 * safeEnv.tpsToleranceFactor()) {
                state.airStrafeStreak++;
                if (state.airStrafeStreak >= 3) {
                    state.prevDist = dist;
                    return CheckResult.flag(
                            0.84,
                            1.05,
                            String.format("air_strafe_accel xz=%.3f prev=%.3f streak=%d",
                                    dist, state.prevDist, state.airStrafeStreak)
                    );
                }
            } else {
                state.airStrafeStreak = Math.max(0, state.airStrafeStreak - 1);
            }
            state.prevDist = dist;
            state.hasPrevDist = true;
        }
        return CheckResult.PASS;
    }
}
