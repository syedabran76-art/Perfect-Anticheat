package com.narostudios.perfectanticheat.core.checks.movement;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.physics.MovementPredictor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects sustained mid-air hovering, anti-gravity, or upward acceleration violating vanilla gravity.
 */
public final class FlyCheck implements Check {
    private static final class FlyState {
        boolean hasPrevDy;
        double prevDy;
        int hoverStreak;

        void reset() {
            hasPrevDy = false;
            prevDy = 0.0;
            hoverStreak = 0;
        }
    }

    private final MovementPredictor predictor = new MovementPredictor();
    private final Map<UUID, FlyState> states = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "Movement.Fly";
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
        if (current.type() != PacketType.POSITION && current.type() != PacketType.POSITION_LOOK) {
            return CheckResult.PASS;
        }
        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        FlyState state = states.computeIfAbsent(current.playerId(), id -> new FlyState());

        synchronized (state) {
            var col = safeEnv.collision();
            if (previous == null
                    || current.onGround()
                    || current.inLiquid()
                    || current.gliding()
                    || safeEnv.onClimbable()
                    || safeEnv.onSlime()
                    || col.inCobweb()
                    || col.onHoney()
                    || safeEnv.hasJumpBoost()
                    || safeEnv.knockbackGrace()
                    || safeEnv.joinOrTeleportGrace()) {
                state.reset();
                return CheckResult.PASS;
            }

            double dy = predictor.verticalDelta(current, previous);
            double latencyMargin = Math.min(estimatedRttMs, 350.0) * 0.0005;
            double bedrockStepGrace = safeEnv.bedrockClient() ? 0.15 : 0.0;
            double stepGrace = col.horizontallyCollided() ? MovementPredictor.STEP_HEIGHT : 0.0;

            if (previous.onGround()
                    && dy > Math.max(MovementPredictor.JUMP_VELOCITY + 0.18, stepGrace) + latencyMargin + bedrockStepGrace) {
                state.prevDy = dy;
                state.hasPrevDy = true;
                return CheckResult.flag(0.89, 1.3, String.format("high_jump_dy=%.3f", dy));
            }

            if (!previous.onGround()) {
                if (dy > MovementPredictor.JUMP_VELOCITY + 0.12 + latencyMargin + bedrockStepGrace) {
                    state.prevDy = dy;
                    state.hasPrevDy = true;
                    return CheckResult.flag(0.92, 1.5, String.format("unexpected_upward_dy=%.3f", dy));
                }

                if (state.hasPrevDy) {
                    double residual = predictor.minVerticalResidual(dy, state.prevDy, false, false, safeEnv);
                    double bedrockHoverGrace = safeEnv.bedrockClient() ? 0.08 : 0.0;
                    double tolerance = (0.05 + latencyMargin + bedrockHoverGrace) * safeEnv.tpsToleranceFactor();
                    if (residual > tolerance && dy > -0.15) {
                        state.hoverStreak++;
                        if (state.hoverStreak >= 3) {
                            double predictedDy = predictor.predictNextDeltaY(state.prevDy, false, false);
                            state.prevDy = dy;
                            return CheckResult.flag(
                                    0.88,
                                    1.25,
                                    String.format("gravity_violation_dy=%.3f predicted=%.3f residual=%.3f streak=%d",
                                            dy, predictedDy, residual, state.hoverStreak)
                            );
                        }
                    } else {
                        state.hoverStreak = 0;
                    }
                }
            } else {
                state.hoverStreak = 0;
            }

            state.prevDy = dy;
            state.hasPrevDy = true;
            return CheckResult.PASS;
        }
    }
}
