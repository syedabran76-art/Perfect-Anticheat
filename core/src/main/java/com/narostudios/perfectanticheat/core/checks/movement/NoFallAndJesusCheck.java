package com.narostudios.perfectanticheat.core.checks.movement;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.core.physics.MovementPredictor;

/**
 * Detects NoFall & Jesus anomalies (spoofed ground while descending rapidly or walking flat on liquid).
 */
public final class NoFallAndJesusCheck implements Check {
    private final MovementPredictor predictor = new MovementPredictor();

    @Override
    public String name() {
        return "Movement.NoFallJesus";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.MOVEMENT;
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        if (previous == null) {
            return CheckResult.PASS;
        }
        double dy = predictor.verticalDelta(current, previous);
        if (current.onGround() && !previous.onGround() && dy < -0.65 && !current.inLiquid()) {
            return CheckResult.flag(0.82, 1.0, String.format("spoofed_ground_fall_dy=%.3f", dy));
        }
        if (current.inLiquid() && current.onGround() && Math.abs(dy) < 0.001 && predictor.horizontalDistance(current, previous) > 0.28) {
            return CheckResult.flag(0.80, 1.0, "liquid_surface_walk");
        }
        return CheckResult.PASS;
    }
}
