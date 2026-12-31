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
        double serverTps,
        int clientProtocolVersion,
        boolean joinOrTeleportGrace,
        boolean bedrockClient,
        CollisionContext collision
) {
    public static final int LATEST_PROTOCOL_VERSION = 770;

    public static final EnvironmentContext NORMAL =
            new EnvironmentContext(false, false, false, false, false, false, 20.0, LATEST_PROTOCOL_VERSION, false, false, CollisionContext.NONE);

    public EnvironmentContext(
            boolean onIce,
            boolean onSlime,
            boolean onClimbable,
            boolean hasSpeedEffect,
            boolean hasJumpBoost,
            boolean knockbackGrace,
            double serverTps
    ) {
        this(onIce, onSlime, onClimbable, hasSpeedEffect, hasJumpBoost, knockbackGrace, serverTps, LATEST_PROTOCOL_VERSION, false, false, CollisionContext.NONE);
    }

    public EnvironmentContext(
            boolean onIce,
            boolean onSlime,
            boolean onClimbable,
            boolean hasSpeedEffect,
            boolean hasJumpBoost,
            boolean knockbackGrace,
            double serverTps,
            int clientProtocolVersion
    ) {
        this(onIce, onSlime, onClimbable, hasSpeedEffect, hasJumpBoost, knockbackGrace, serverTps, clientProtocolVersion, false, false, CollisionContext.NONE);
    }

    public EnvironmentContext(
            boolean onIce,
            boolean onSlime,
            boolean onClimbable,
            boolean hasSpeedEffect,
            boolean hasJumpBoost,
            boolean knockbackGrace,
            double serverTps,
            int clientProtocolVersion,
            boolean joinOrTeleportGrace,
            boolean bedrockClient
    ) {
        this(onIce, onSlime, onClimbable, hasSpeedEffect, hasJumpBoost, knockbackGrace, serverTps, clientProtocolVersion, joinOrTeleportGrace, bedrockClient, CollisionContext.NONE);
    }

    public EnvironmentContext {
        if (!Double.isFinite(serverTps) || serverTps <= 0.0 || serverTps > 20.0) {
            serverTps = 20.0;
        }
        if (clientProtocolVersion <= 0) {
            clientProtocolVersion = LATEST_PROTOCOL_VERSION;
        }
        if (collision == null) {
            collision = CollisionContext.NONE;
        }
    }

    public double tpsToleranceFactor() {
        return serverTps < 18.0 ? Math.min(1.5, 20.0 / Math.max(10.0, serverTps)) : 1.0;
    }

    public boolean isLegacy18Client() {
        return clientProtocolVersion > 0 && clientProtocolVersion <= 47;
    }

    public boolean isPre121Client() {
        return clientProtocolVersion > 0 && clientProtocolVersion < 767;
    }
}
