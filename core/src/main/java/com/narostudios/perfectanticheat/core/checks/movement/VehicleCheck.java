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
 * Detects impossible vehicle/boat/mount horizontal speeds and sustained mid-air vehicle hover
 * via {@link PacketType#VEHICLE_MOVE}.
 */
public final class VehicleCheck implements Check {
    private static final class VehicleState {
        PacketFrame lastVehicleFrame;
        int speedStreak;
        int hoverStreak;
    }

    private final MovementPredictor predictor = new MovementPredictor();
    private final Map<UUID, VehicleState> states = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "Movement.Vehicle";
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
        if (current.type() != PacketType.VEHICLE_MOVE) {
            return CheckResult.PASS;
        }
        VehicleState state = states.computeIfAbsent(current.playerId(), id -> new VehicleState());
        PacketFrame prev = state.lastVehicleFrame;
        state.lastVehicleFrame = current;
        if (prev == null) {
            return CheckResult.PASS;
        }

        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        if (safeEnv.joinOrTeleportGrace() || safeEnv.knockbackGrace()) {
            state.speedStreak = 0;
            state.hoverStreak = 0;
            return CheckResult.PASS;
        }

        double horiz = predictor.horizontalDistance(current, prev);
        double dy = current.y() - prev.y();
        double baseLimit = safeEnv.onIce() ? 2.40 : 0.95;
        double limit = baseLimit * safeEnv.tpsToleranceFactor() + Math.min(estimatedRttMs, 350.0) * 0.001;

        if (horiz > limit) {
            state.speedStreak++;
            if (state.speedStreak >= 3) {
                double vlDelta = Math.min(2.5, (horiz - limit) * 2.0);
                double confidence = Math.min(0.95, 0.65 + state.speedStreak * 0.06);
                return CheckResult.flag(confidence, vlDelta,
                        String.format("vehicle speed=%.3f limit=%.3f streak=%d", horiz, limit, state.speedStreak));
            }
        } else {
            state.speedStreak = Math.max(0, state.speedStreak - 1);
        }

        if (!current.inLiquid() && !safeEnv.onSlime() && dy > 0.15) {
            state.hoverStreak++;
            if (state.hoverStreak >= 4) {
                double confidence = Math.min(0.95, 0.65 + state.hoverStreak * 0.06);
                return CheckResult.flag(confidence, 1.5,
                        String.format("vehicle hover dy=%.3f streak=%d", dy, state.hoverStreak));
            }
        } else {
            state.hoverStreak = 0;
        }
        return CheckResult.PASS;
    }
}
