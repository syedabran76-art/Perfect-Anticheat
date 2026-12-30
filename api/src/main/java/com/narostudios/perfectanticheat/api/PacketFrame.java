package com.narostudios.perfectanticheat.api;

import java.util.Objects;
import java.util.UUID;

/**
 * Immutable packet event normalized from Netty / PacketEvents into the core pipeline.
 */
public record PacketFrame(
        UUID playerId,
        PacketType type,
        long timestampNanos,
        double x,
        double y,
        double z,
        float yaw,
        float pitch,
        boolean onGround,
        boolean inLiquid,
        boolean gliding,
        double targetDistance,
        long sequenceId
) {
    public PacketFrame {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(type, "type");
    }

    public boolean hasFiniteCoordinates() {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
                && Float.isFinite(yaw) && Float.isFinite(pitch);
    }
}
