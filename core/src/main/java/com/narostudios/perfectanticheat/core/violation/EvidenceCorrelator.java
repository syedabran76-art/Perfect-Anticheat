package com.narostudios.perfectanticheat.core.violation;

import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Time-windowed multi-signal evidence correlator.
 * Dampens weak signals under high jitter, low TPS, high RTT, or Bedrock transport,
 * deduplicates rapid dependent observations from the same check, and rewards independent
 * corroborating signals across categories.
 */
public final class EvidenceCorrelator {
    private static final long CORRELATION_WINDOW_NANOS = 15_000_000_000L; // 15s
    private static final long BURST_DEDUP_NANOS = 20_000_000L;           // 20ms

    private static final class SignalRecord {
        final CheckCategory category;
        long lastNanos;

        SignalRecord(CheckCategory category, long lastNanos) {
            this.category = category;
            this.lastNanos = lastNanos;
        }
    }

    private static final class PlayerCorrelationWindow {
        final Map<String, SignalRecord> recentChecks = new HashMap<>();
    }

    private final Map<UUID, PlayerCorrelationWindow> windows = new ConcurrentHashMap<>();

    public void removePlayer(UUID playerId) {
        if (playerId != null) {
            windows.remove(playerId);
        }
    }

    public CheckResult correlate(CheckResult raw, double rttMs, double jitterMs, EnvironmentContext env, double minConfidence) {
        return correlate(null, null, null, raw, rttMs, jitterMs, env, minConfidence, System.nanoTime());
    }

    public CheckResult correlate(
            UUID playerId,
            String checkName,
            CheckCategory category,
            CheckResult raw,
            double rttMs,
            double jitterMs,
            EnvironmentContext env,
            double minConfidence,
            long nowNanos
    ) {
        if (!raw.flagged()) {
            return CheckResult.PASS;
        }
        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;

        double penalty = 0.0;
        if (jitterMs > 40.0) {
            penalty += Math.min(0.18, (jitterMs - 40.0) * 0.002);
        }
        if (safeEnv.serverTps() < 18.0) {
            penalty += Math.min(0.20, (18.0 - safeEnv.serverTps()) * 0.025);
        }
        if (rttMs > 250.0) {
            penalty += 0.06;
        }
        if (safeEnv.bedrockClient()) {
            penalty += 0.04;
        }

        double multiSignalBonus = 0.0;
        double severityScale = 1.0;

        if (playerId != null && checkName != null && category != null) {
            PlayerCorrelationWindow window = windows.computeIfAbsent(playerId, id -> new PlayerCorrelationWindow());
            synchronized (window) {
                Iterator<Map.Entry<String, SignalRecord>> it = window.recentChecks.entrySet().iterator();
                int independentOtherCategories = 0;
                while (it.hasNext()) {
                    Map.Entry<String, SignalRecord> entry = it.next();
                    long age = nowNanos - entry.getValue().lastNanos;
                    if (age < 0L || age > CORRELATION_WINDOW_NANOS) {
                        it.remove();
                    } else if (!entry.getKey().equals(checkName) && entry.getValue().category != category) {
                        independentOtherCategories++;
                    }
                }

                SignalRecord existing = window.recentChecks.get(checkName);
                if (existing != null && (nowNanos - existing.lastNanos) >= 0L
                        && (nowNanos - existing.lastNanos) < BURST_DEDUP_NANOS) {
                    // Prevent burst duplicate packets from artificially inflating VL
                    severityScale = 0.35;
                }
                window.recentChecks.put(checkName, new SignalRecord(category, nowNanos));

                if (independentOtherCategories > 0) {
                    multiSignalBonus = Math.min(0.08, independentOtherCategories * 0.04);
                }
            }
        }

        double adjustedConfidence = Math.min(1.0, Math.max(0.0, raw.confidence() - penalty + multiSignalBonus));
        if (adjustedConfidence < minConfidence) {
            return CheckResult.PASS;
        }
        double adjustedSeverity = raw.severity() * severityScale * (adjustedConfidence / Math.max(0.01, raw.confidence()));
        return CheckResult.flag(adjustedConfidence, adjustedSeverity, raw.evidence());
    }
}
