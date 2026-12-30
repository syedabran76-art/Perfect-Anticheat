package com.narostudios.perfectanticheat.core.physics;

import com.narostudios.perfectanticheat.api.PacketFrame;

/**
 * Lightweight Minecraft Java Edition vertical & horizontal movement predictor.
 */
public final class MovementPredictor {
    public static final double GRAVITY = 0.08;
    public static final double VERTICAL_DRAG = 0.98;
    public static final double JUMP_VELOCITY = 0.42;

    public double predictNextDeltaY(double previousDeltaY, boolean wasOnGround, boolean inLiquid) {
        if (inLiquid) {
            return previousDeltaY * 0.8 - 0.02;
        }
        if (wasOnGround) {
            return 0.0;
        }
        return (previousDeltaY - GRAVITY) * VERTICAL_DRAG;
    }

    public double horizontalDistance(PacketFrame current, PacketFrame previous) {
        double dx = current.x() - previous.x();
        double dz = current.z() - previous.z();
        return Math.hypot(dx, dz);
    }

    public double verticalDelta(PacketFrame current, PacketFrame previous) {
        return current.y() - previous.y();
    }
}
