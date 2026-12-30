package com.narostudios.perfectanticheat.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable alert event emitted by the ViolationEngine when a check flags a player.
 */
public record ViolationEvent(
        UUID playerId,
        String playerName,
        String checkName,
        CheckCategory category,
        double totalViolationLevel,
        double confidence,
        String evidence,
        Instant timestamp
) {
}
