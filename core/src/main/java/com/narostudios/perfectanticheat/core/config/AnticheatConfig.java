package com.narostudios.perfectanticheat.core.config;

import java.util.Collections;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

/**
 * Immutable configuration for Perfect Anticheat core engines and check thresholds.
 */
public record AnticheatConfig(
        double maxHorizontalSpeedPerTick,
        double maxReachBlocks,
        double maxLatencyCompensationMs,
        double violationDecayPerSecond,
        double alertThreshold,
        double minCorrelatedConfidence,
        int maxClicksPerSecond,
        int replayBufferCapacity,
        boolean debugMode,
        Set<String> disabledChecks
) {
    public AnticheatConfig {
        if (maxHorizontalSpeedPerTick <= 0.0 || maxReachBlocks <= 0.0 || alertThreshold <= 0.0) {
            throw new IllegalArgumentException("Thresholds must be positive");
        }
        if (!Double.isFinite(violationDecayPerSecond) || violationDecayPerSecond < 0.0) {
            throw new IllegalArgumentException("violationDecayPerSecond must be finite >= 0");
        }
        if (!Double.isFinite(maxLatencyCompensationMs) || maxLatencyCompensationMs < 0.0) {
            throw new IllegalArgumentException("maxLatencyCompensationMs must be finite >= 0");
        }
        if (replayBufferCapacity < 16) {
            throw new IllegalArgumentException("replayBufferCapacity must be >= 16");
        }
        disabledChecks = disabledChecks == null ? Set.of() : Set.copyOf(disabledChecks);
    }

    public static AnticheatConfig defaults() {
        return new AnticheatConfig(
                0.72,
                3.15,
                350.0,
                0.25,
                5.0,
                0.65,
                20,
                256,
                false,
                Set.of()
        );
    }

    public boolean isCheckEnabled(String checkName) {
        return !disabledChecks.contains(checkName);
    }

    public AnticheatConfig withCheckEnabled(String checkName, boolean enabled) {
        Set<String> next = new HashSet<>(disabledChecks);
        if (enabled) {
            next.remove(checkName);
        } else {
            next.add(checkName);
        }
        return new AnticheatConfig(
                maxHorizontalSpeedPerTick, maxReachBlocks, maxLatencyCompensationMs,
                violationDecayPerSecond, alertThreshold, minCorrelatedConfidence,
                maxClicksPerSecond, replayBufferCapacity, debugMode,
                Collections.unmodifiableSet(next)
        );
    }

    public static AnticheatConfig fromProperties(Properties props) {
        AnticheatConfig d = defaults();
        double speed = Double.parseDouble(props.getProperty("maxHorizontalSpeedPerTick", String.valueOf(d.maxHorizontalSpeedPerTick())));
        double reach = Double.parseDouble(props.getProperty("maxReachBlocks", String.valueOf(d.maxReachBlocks())));
        double rtt = Double.parseDouble(props.getProperty("maxLatencyCompensationMs", String.valueOf(d.maxLatencyCompensationMs())));
        double decay = Double.parseDouble(props.getProperty("violationDecayPerSecond", String.valueOf(d.violationDecayPerSecond())));
        double threshold = Double.parseDouble(props.getProperty("alertThreshold", String.valueOf(d.alertThreshold())));
        double minConf = Double.parseDouble(props.getProperty("minCorrelatedConfidence", String.valueOf(d.minCorrelatedConfidence())));
        int maxCps = Integer.parseInt(props.getProperty("maxClicksPerSecond", String.valueOf(d.maxClicksPerSecond())));
        int replayCap = Integer.parseInt(props.getProperty("replayBufferCapacity", String.valueOf(d.replayBufferCapacity())));
        boolean debug = Boolean.parseBoolean(props.getProperty("debugMode", String.valueOf(d.debugMode())));
        String disabledRaw = props.getProperty("disabledChecks", "");
        Set<String> disabled = new HashSet<>();
        for (String s : disabledRaw.split(",")) {
            if (!s.isBlank()) {
                disabled.add(s.trim());
            }
        }
        return new AnticheatConfig(speed, reach, rtt, decay, threshold, minConf, maxCps, replayCap, debug, disabled);
    }
}
