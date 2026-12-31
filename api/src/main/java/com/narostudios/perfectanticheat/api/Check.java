package com.narostudios.perfectanticheat.api;

/**
 * Contract for all Perfect Anticheat detection checks.
 */
public interface Check {
    String name();

    CheckCategory category();

    CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs);

    default CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs, EnvironmentContext env) {
        return evaluate(current, previous, estimatedRttMs);
    }

    default boolean isExperimental() {
        return false;
    }

    default void removePlayer(java.util.UUID playerId) {
    }
}
