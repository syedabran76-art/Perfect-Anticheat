package com.narostudios.perfectanticheat.core.violation;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckConfig;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe, decaying violation tracker with per-check maxVl/setback/experimental support,
 * alert history buffer, and per-player disconnect eviction.
 */
public final class ViolationEngine {
    private record VlEntry(double vl, long lastNanos) {
    }

    private static final int MAX_RECENT_ALERTS = 128;

    private volatile AnticheatConfig config;
    private final Map<UUID, Map<String, VlEntry>> violationLevels = new ConcurrentHashMap<>();
    private final Deque<ViolationEvent> recentAlerts = new ArrayDeque<>(MAX_RECENT_ALERTS);

    public ViolationEngine(AnticheatConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    public void updateConfig(AnticheatConfig newConfig) {
        this.config = Objects.requireNonNull(newConfig, "newConfig");
    }

    public Optional<ViolationEvent> record(UUID playerId, String playerName, Check check, CheckResult result, long nowNanos) {
        AnticheatConfig activeConfig = this.config;
        CheckConfig checkCfg = activeConfig.checkConfig(check.name());
        if (!checkCfg.enabled()) {
            return Optional.empty();
        }
        boolean effectiveExperimental = check.isExperimental() || checkCfg.experimental();
        boolean effectiveSetback = checkCfg.setback() && !effectiveExperimental;
        double maxVl = checkCfg.maxVl();

        Map<String, VlEntry> playerMap = violationLevels.computeIfAbsent(playerId, id -> new ConcurrentHashMap<>());
        AtomicReference<ViolationEvent> emitted = new AtomicReference<>();

        playerMap.compute(check.name(), (name, prev) -> {
            long prevTime = prev != null ? prev.lastNanos() : nowNanos;
            double prevVl = prev != null ? prev.vl() : 0.0;
            double elapsedSec = Math.max(0.0, (nowNanos - prevTime) / 1_000_000_000.0);
            double decayed = Math.max(0.0, prevVl - elapsedSec * activeConfig.violationDecayPerSecond());

            if (!result.flagged()) {
                return new VlEntry(decayed, nowNanos);
            }

            double updated = decayed + result.severity();
            if (updated >= activeConfig.alertThreshold() || updated >= maxVl) {
                ViolationEvent ev = new ViolationEvent(
                        playerId,
                        playerName,
                        check.name(),
                        check.category(),
                        updated,
                        result.confidence(),
                        result.evidence(),
                        Instant.now(),
                        maxVl,
                        effectiveSetback,
                        effectiveExperimental,
                        updated >= maxVl
                );
                emitted.set(ev);
                synchronized (recentAlerts) {
                    if (recentAlerts.size() >= MAX_RECENT_ALERTS) {
                        recentAlerts.removeFirst();
                    }
                    recentAlerts.addLast(ev);
                }
            }
            return new VlEntry(updated, nowNanos);
        });

        return Optional.ofNullable(emitted.get());
    }

    public double currentVl(UUID playerId, String checkName) {
        Map<String, VlEntry> playerMap = violationLevels.get(playerId);
        if (playerMap == null) {
            return 0.0;
        }
        VlEntry entry = playerMap.get(checkName);
        return entry != null ? entry.vl() : 0.0;
    }

    public void resetVl(UUID playerId, String checkName) {
        Map<String, VlEntry> playerMap = violationLevels.get(playerId);
        if (playerMap != null) {
            playerMap.remove(checkName);
        }
    }

    public Map<String, Double> snapshotFor(UUID playerId) {
        Map<String, VlEntry> playerMap = violationLevels.get(playerId);
        if (playerMap == null) {
            return Map.of();
        }
        Map<String, Double> out = new HashMap<>();
        playerMap.forEach((k, v) -> out.put(k, v.vl()));
        return Map.copyOf(out);
    }

    public List<ViolationEvent> recentAlerts() {
        synchronized (recentAlerts) {
            return List.copyOf(recentAlerts);
        }
    }

    public void remove(UUID playerId) {
        violationLevels.remove(playerId);
    }
}
