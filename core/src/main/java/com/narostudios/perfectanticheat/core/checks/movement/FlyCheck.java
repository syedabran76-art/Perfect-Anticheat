package com.narostudios.perfectanticheat.core.checks.movement;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.physics.MovementPredictor;

/**
 * Detects sustained mid-air hovering or upward acceleration violating vanilla gravity.
 */
public final class FlyCheck implements Check {
    private final MovementPredictor predictor = new MovementPredictor();

    @Override
    public String name() {
        return "Movement.Fly";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.MOVEMENT;
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        if (previous == null || current.onGround() || current.inLiquid() || current.gliding()) {
            return CheckResult.PASS;
        }
        if (current.type() != PacketType.POSITION && current.type() != PacketType.POSITION_LOOK) {
            return CheckResult.PASS;
        }
        double dy = predictor.verticalDelta(current, previous);
        double latencyMargin = Math.min(estimatedRttMs, 350.0) * 0.0005;
        if (!previous.onGround() && dy > MovementPredictor.JUMP_VELOCITY + 0.12 + latencyMargin) {
            return CheckResult.flag(0.92, 1.5, String.format("unexpected_upward_dy=%.3f", dy));
        }
        return CheckResult.PASS;
    }
}
