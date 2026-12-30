package com.narostudios.perfectanticheat.api;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Read-only player diagnostic snapshot for admin commands, replay debugging, and Admin UI export.
 */
public record PlayerProfileSnapshot(
        UUID playerId,
        String playerName,
        double estimatedRttMs,
        double jitterMs,
        int airTicks,
        int recentClicksPerSecond,
        Map<String, Double> checkViolationLevels,
        List<PacketFrame> recentFrames
) {
}
