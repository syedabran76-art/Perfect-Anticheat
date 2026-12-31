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
 * Detects NoFall & Jesus anomalies (spoofed mid-air ground while falling or sustained walking flat on liquid).
 */
public final class NoFallAndJesusCheck implements Check {
    private static final class NoFallJesusState {
        int airTicks;
        double predictedFallDistance;
        boolean claimedGroundWhileFalling;
        int liquidWalkTicks;

        void resetAir() {
            airTicks = 0;
            predictedFallDistance = 0.0;
            claimedGroundWhileFalling = false;
        }
    }

    private final MovementPredictor predictor = new MovementPredictor();
    private final Map<UUID, NoFallJesusState> states = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "Movement.NoFallJesus";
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
        if (previous == null) {
            return CheckResult.PASS;
        }
        if (current.type() != PacketType.POSITION
                && current.type() != PacketType.POSITION_LOOK
                && current.type() != PacketType.FLYING) {
            return CheckResult.PASS;
        }

        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        NoFallJesusState state = states.computeIfAbsent(current.playerId(), id -> new NoFallJesusState());
        double dy = predictor.verticalDelta(current, previous);

        synchronized (state) {
            if (current.inLiquid() || current.gliding() || safeEnv.onClimbable()) {
                state.resetAir();
            } else {
                if (state.claimedGroundWhileFalling) {
                    state.claimedGroundWhileFalling = false;
                    if (dy < -0.20) {
                        double fall = state.predictedFallDistance;
                        state.resetAir();
                        return CheckResult.flag(0.86, 1.2,
                                String.format("spoofed_ground_mid_air_dy=%.3f fall=%.2f", dy, fall));
                    }
                }

                if (!current.onGround()) {
                    state.airTicks++;
                    if (dy < 0.0) {
                        state.predictedFallDistance += -dy;
                    }
                } else if (safeEnv.collision().groundSupported()) {
                    if (!previous.onGround() && state.airTicks >= 4 && state.predictedFallDistance >= 2.0 && dy < -0.35) {
                        state.claimedGroundWhileFalling = true;
                    } else {
                        state.resetAir();
                    }
                } else {
                    if (!previous.onGround() && state.airTicks >= 4 && state.predictedFallDistance >= 2.0 && dy < -0.35) {
                        // Defer flagging until the next movement tick confirms continued falling rather than a legitimate landing.
                        state.claimedGroundWhileFalling = true;
                    } else if (previous.onGround() && state.airTicks >= 4 && dy < -0.35) {
                        double fall = state.predictedFallDistance;
                        state.resetAir();
                        return CheckResult.flag(0.86, 1.2,
                                String.format("spoofed_ground_fall_dy=%.3f fall=%.2f", dy, fall));
                    } else {
                        state.resetAir();
                    }
                }
            }

            if (current.inLiquid()
                    && current.onGround()
                    && Math.abs(dy) < 0.005
                    && predictor.horizontalDistance(current, previous) > 0.25) {
                state.liquidWalkTicks++;
                if (state.liquidWalkTicks >= 3) {
                    return CheckResult.flag(0.84, 1.0,
                            String.format("liquid_surface_walk_ticks=%d", state.liquidWalkTicks));
                }
            } else {
                state.liquidWalkTicks = 0;
            }
        }
        return CheckResult.PASS;
    }
}
