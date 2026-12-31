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
        Instant timestamp,
        double maxVl,
        boolean setback,
        boolean experimental,
        boolean maxVlReached
) {
    public ViolationEvent(
            UUID playerId,
            String playerName,
            String checkName,
            CheckCategory category,
            double totalViolationLevel,
            double confidence,
            String evidence,
            Instant timestamp
    ) {
        this(playerId, playerName, checkName, category, totalViolationLevel, confidence, evidence, timestamp,
                20.0, true, false, totalViolationLevel >= 20.0);
    }

    public boolean shouldSetback() {
        return setback && !experimental;
    }

    public boolean shouldPunish() {
        return maxVlReached && !experimental;
    }
}
