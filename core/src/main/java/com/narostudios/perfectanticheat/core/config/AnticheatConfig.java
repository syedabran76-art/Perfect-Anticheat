package com.narostudios.perfectanticheat.core.config;

import com.narostudios.perfectanticheat.api.CheckConfig;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Immutable configuration for Perfect Anticheat core engines and per-check thresholds.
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
        Set<String> disabledChecks,
        Map<String, CheckConfig> checkConfigs
) {
    public AnticheatConfig(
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
        this(
                maxHorizontalSpeedPerTick,
                maxReachBlocks,
                maxLatencyCompensationMs,
                violationDecayPerSecond,
                alertThreshold,
                minCorrelatedConfidence,
                maxClicksPerSecond,
                replayBufferCapacity,
                debugMode,
                disabledChecks,
                Map.of()
        );
    }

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
        checkConfigs = checkConfigs == null ? Map.of() : Map.copyOf(checkConfigs);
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
                Set.of(),
                Map.of()
        );
    }

    public CheckConfig checkConfig(String checkName) {
        CheckConfig base = checkConfigs.getOrDefault(checkName, CheckConfig.DEFAULT);
        if (disabledChecks.contains(checkName) && base.enabled()) {
            return base.withEnabled(false);
        }
        return base;
    }

    public boolean isCheckEnabled(String checkName) {
        return checkConfig(checkName).enabled();
    }

    public AnticheatConfig withCheckEnabled(String checkName, boolean enabled) {
        Set<String> nextDisabled = new HashSet<>(disabledChecks);
        if (enabled) {
            nextDisabled.remove(checkName);
        } else {
            nextDisabled.add(checkName);
        }
        Map<String, CheckConfig> nextConfigs = new HashMap<>(checkConfigs);
        CheckConfig existing = nextConfigs.getOrDefault(checkName, CheckConfig.DEFAULT);
        nextConfigs.put(checkName, existing.withEnabled(enabled));
        return new AnticheatConfig(
                maxHorizontalSpeedPerTick, maxReachBlocks, maxLatencyCompensationMs,
                violationDecayPerSecond, alertThreshold, minCorrelatedConfidence,
                maxClicksPerSecond, replayBufferCapacity, debugMode,
                Collections.unmodifiableSet(nextDisabled),
                Collections.unmodifiableMap(nextConfigs)
        );
    }

    public AnticheatConfig withCheckConfig(String checkName, CheckConfig checkConfig) {
        Map<String, CheckConfig> nextConfigs = new HashMap<>(checkConfigs);
        nextConfigs.put(checkName, checkConfig);
        Set<String> nextDisabled = new HashSet<>(disabledChecks);
        if (checkConfig.enabled()) {
            nextDisabled.remove(checkName);
        } else {
            nextDisabled.add(checkName);
        }
        return new AnticheatConfig(
                maxHorizontalSpeedPerTick, maxReachBlocks, maxLatencyCompensationMs,
                violationDecayPerSecond, alertThreshold, minCorrelatedConfidence,
                maxClicksPerSecond, replayBufferCapacity, debugMode,
                Collections.unmodifiableSet(nextDisabled),
                Collections.unmodifiableMap(nextConfigs)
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

        Map<String, CheckConfig> perCheck = new HashMap<>();
        Set<String> checkNames = new HashSet<>();
        for (String key : props.stringPropertyNames()) {
            if (key.startsWith("checks.")) {
                String rest = key.substring("checks.".length());
                int lastDot = rest.lastIndexOf('.');
                if (lastDot > 0) {
                    checkNames.add(rest.substring(0, lastDot));
                }
            }
        }
        for (String checkName : checkNames) {
            String prefix = "checks." + checkName + ".";
            boolean enabled = Boolean.parseBoolean(props.getProperty(prefix + "enabled", String.valueOf(!disabled.contains(checkName))));
            boolean experimental = Boolean.parseBoolean(props.getProperty(prefix + "experimental", "false"));
            boolean setback = Boolean.parseBoolean(props.getProperty(prefix + "setback", "true"));
            double maxVl = Double.parseDouble(props.getProperty(prefix + "maxVl", "20.0"));
            perCheck.put(checkName, new CheckConfig(enabled, experimental, setback, maxVl));
            if (!enabled) {
                disabled.add(checkName);
            }
        }

        return new AnticheatConfig(speed, reach, rtt, decay, threshold, minConf, maxCps, replayCap, debug, disabled, perCheck);
    }
}
