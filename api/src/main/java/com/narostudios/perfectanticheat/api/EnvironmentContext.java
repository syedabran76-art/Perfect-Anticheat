package com.narostudios.perfectanticheat.api;

/**
 * Transport-agnostic world and physics context for legitimate Minecraft mechanics.
 */
public record EnvironmentContext(
        boolean onIce,
        boolean onSlime,
        boolean onClimbable,
        boolean hasSpeedEffect,
        boolean hasJumpBoost,
        boolean knockbackGrace,
        double serverTps
) {
    public static final EnvironmentContext NORMAL =
            new EnvironmentContext(false, false, false, false, false, false, 20.0);

    public EnvironmentContext {
        if (!Double.isFinite(serverTps) || serverTps <= 0.0 || serverTps > 20.0) {
            serverTps = 20.0;
        }
    }

    public double tpsToleranceFactor() {
        return serverTps < 18.0 ? Math.min(1.5, 20.0 / Math.max(10.0, serverTps)) : 1.0;
    }
}
