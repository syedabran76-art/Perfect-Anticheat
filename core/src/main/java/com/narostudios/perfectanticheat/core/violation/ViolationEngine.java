package com.narostudios.perfectanticheat.core.violation;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe, decaying violation tracker with per-player disconnect eviction.
 */
public final class ViolationEngine {
    private record VlEntry(double vl, long lastNanos) {
    }

    private final AnticheatConfig config;
    private final Map<UUID, Map<String, VlEntry>> violationLevels = new ConcurrentHashMap<>();

    public ViolationEngine(AnticheatConfig config) {
        this.config = config;
    }

    public Optional<ViolationEvent> record(UUID playerId, String playerName, Check check, CheckResult result, long nowNanos) {
        Map<String, VlEntry> playerMap = violationLevels.computeIfAbsent(playerId, id -> new ConcurrentHashMap<>());
        AtomicReference<ViolationEvent> emitted = new AtomicReference<>();

        playerMap.compute(check.name(), (name, prev) -> {
            long prevTime = prev != null ? prev.lastNanos() : nowNanos;
            double prevVl = prev != null ? prev.vl() : 0.0;
            double elapsedSec = Math.max(0.0, (nowNanos - prevTime) / 1_000_000_000.0);
            double decayed = Math.max(0.0, prevVl - elapsedSec * config.violationDecayPerSecond());

            if (!result.flagged()) {
                return new VlEntry(decayed, nowNanos);
            }

            double updated = decayed + result.severity();
            if (updated >= config.alertThreshold()) {
                emitted.set(new ViolationEvent(
                        playerId,
                        playerName,
                        check.name(),
                        check.category(),
                        updated,
                        result.confidence(),
                        result.evidence(),
                        Instant.now()
                ));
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

    public void remove(UUID playerId) {
        violationLevels.remove(playerId);
    }
}
