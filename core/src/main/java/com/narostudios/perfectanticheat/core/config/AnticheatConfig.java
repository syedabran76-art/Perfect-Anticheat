package com.narostudios.perfectanticheat.core.config;

/**
 * Immutable configuration for Perfect Anticheat core engines and check thresholds.
 */
public record AnticheatConfig(
        double maxHorizontalSpeedPerTick,
        double maxReachBlocks,
        double maxLatencyCompensationMs,
        double violationDecayPerSecond,
        double alertThreshold,
        int replayBufferCapacity,
        boolean debugMode
) {
    public AnticheatConfig {
        if (maxHorizontalSpeedPerTick <= 0.0 || maxReachBlocks <= 0.0 || alertThreshold <= 0.0) {
            throw new IllegalArgumentException("Thresholds must be positive");
        }
        if (replayBufferCapacity < 16) {
            throw new IllegalArgumentException("replayBufferCapacity must be >= 16");
        }
    }

    public static AnticheatConfig defaults() {
        return new AnticheatConfig(
                0.72,   // conservative sprint-jump horizontal cap per tick before modifiers
                3.15,   // survival 3.00 reach + latency/AABB tolerance
                350.0,  // cap RTT compensation at 350ms
                0.25,   // VL decay per second
                5.0,    // alert threshold
                256,    // per-player ring buffer size
                false
        );
    }
}
