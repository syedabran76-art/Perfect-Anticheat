package com.narostudios.perfectanticheat.core.violation;

import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Temporal, family-independent evidence correlator with explainable confidence.
 * Prevents co-occurring dependent checks from artificially inflating confidence,
 * applies exponential time decay across a 20s rolling window, dampens under lag/Bedrock,
 * and records human-auditable confidence explanations.
 */
public final class EvidenceCorrelator {
    public enum SignalFamily {
        MOVEMENT_KINEMATICS,
        COMBAT_KINEMATICS,
        COMBAT_CADENCE,
        NETWORK_TIMING,
        WORLD_INTERACTION
    }

    private static final long CORRELATION_WINDOW_NANOS = 20_000_000_000L; // 20s
    private static final long BURST_DEDUP_NANOS = 20_000_000L;           // 20ms
    private static final long SAME_FAMILY_COOCCUR_NANOS = 150_000_000L;  // 150ms
    private static final double DECAY_TAU_SECONDS = 12.0;

    private static final class SignalRecord {
        final SignalFamily family;
        long lastNanos;
        double lastConfidence;

        SignalRecord(SignalFamily family, long lastNanos, double lastConfidence) {
            this.family = family;
            this.lastNanos = lastNanos;
            this.lastConfidence = lastConfidence;
        }
    }

    private static final class PlayerCorrelationWindow {
        final Map<String, SignalRecord> recentChecks = new HashMap<>();
    }

    private final Map<UUID, PlayerCorrelationWindow> windows = new ConcurrentHashMap<>();

    public static SignalFamily familyFor(String checkName, CheckCategory category) {
        if (checkName != null) {
            if (checkName.equals("Combat.AutoClicker")
                    || checkName.equals("Combat.MaceAndSwap")
                    || checkName.equals("Combat.Velocity")) {
                return SignalFamily.COMBAT_CADENCE;
            }
            if (checkName.startsWith("Combat.")) {
                return SignalFamily.COMBAT_KINEMATICS;
            }
            if (checkName.startsWith("Movement.")) {
                return SignalFamily.MOVEMENT_KINEMATICS;
            }
            if (checkName.startsWith("Network.")) {
                return SignalFamily.NETWORK_TIMING;
            }
            if (checkName.startsWith("PlayerAction.")) {
                return SignalFamily.WORLD_INTERACTION;
            }
        }
        if (category == CheckCategory.COMBAT) {
            return SignalFamily.COMBAT_KINEMATICS;
        }
        if (category == CheckCategory.MOVEMENT) {
            return SignalFamily.MOVEMENT_KINEMATICS;
        }
        if (category == CheckCategory.NETWORK) {
            return SignalFamily.NETWORK_TIMING;
        }
        return SignalFamily.WORLD_INTERACTION;
    }

    public void removePlayer(UUID playerId) {
        if (playerId != null) {
            windows.remove(playerId);
        }
    }

    public String explainPlayer(UUID playerId, long nowNanos) {
        if (playerId == null) {
            return "none";
        }
        PlayerCorrelationWindow window = windows.get(playerId);
        if (window == null) {
            return "0 signals / 0 families";
        }
        synchronized (window) {
            Set<SignalFamily> families = EnumSet.noneOf(SignalFamily.class);
            int activeSignals = 0;
            Iterator<Map.Entry<String, SignalRecord>> it = window.recentChecks.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, SignalRecord> entry = it.next();
                long age = nowNanos - entry.getValue().lastNanos;
                if (age < 0L || age > CORRELATION_WINDOW_NANOS) {
                    it.remove();
                } else {
                    activeSignals++;
                    families.add(entry.getValue().family);
                }
            }
            return activeSignals + " signals / " + families.size() + " families " + families;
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

        double lagPenalty = 0.0;
        if (jitterMs > 40.0) {
            lagPenalty += Math.min(0.18, (jitterMs - 40.0) * 0.002);
        }
        if (safeEnv.serverTps() < 18.0) {
            lagPenalty += Math.min(0.20, (18.0 - safeEnv.serverTps()) * 0.025);
        }
        if (rttMs > 250.0) {
            lagPenalty += 0.06;
        }
        if (safeEnv.bedrockClient()) {
            lagPenalty += 0.04;
        }

        double multiSignalBonus = 0.0;
        double severityScale = 1.0;
        int signalCount = 1;
        int familyCount = 1;

        if (playerId != null && checkName != null && category != null) {
            SignalFamily family = familyFor(checkName, category);
            PlayerCorrelationWindow window = windows.computeIfAbsent(playerId, id -> new PlayerCorrelationWindow());
            synchronized (window) {
                Set<SignalFamily> independentFamilies = EnumSet.of(family);
                double decayedOtherWeight = 0.0;
                boolean coOccurredSameFamily = false;

                Iterator<Map.Entry<String, SignalRecord>> it = window.recentChecks.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<String, SignalRecord> entry = it.next();
                    long ageNanos = nowNanos - entry.getValue().lastNanos;
                    if (ageNanos < 0L || ageNanos > CORRELATION_WINDOW_NANOS) {
                        it.remove();
                        continue;
                    }
                    signalCount++;
                    SignalRecord rec = entry.getValue();
                    if (rec.family != family) {
                        independentFamilies.add(rec.family);
                        double ageSec = ageNanos / 1_000_000_000.0;
                        decayedOtherWeight += rec.lastConfidence * Math.exp(-ageSec / DECAY_TAU_SECONDS);
                    } else if (!entry.getKey().equals(checkName) && ageNanos < SAME_FAMILY_COOCCUR_NANOS) {
                        coOccurredSameFamily = true;
                    }
                }

                SignalRecord existing = window.recentChecks.get(checkName);
                if (existing != null && (nowNanos - existing.lastNanos) >= 0L
                        && (nowNanos - existing.lastNanos) < BURST_DEDUP_NANOS) {
                    severityScale = 0.35;
                } else if (coOccurredSameFamily) {
                    // Dependent co-occurring check in the same family cannot double-count full severity
                    severityScale = 0.60;
                }

                window.recentChecks.put(checkName, new SignalRecord(family, nowNanos, raw.confidence()));
                familyCount = independentFamilies.size();

                if (independentFamilies.size() > 1) {
                    multiSignalBonus = Math.min(0.08, decayedOtherWeight * 0.05);
                }
            }
        }

        double adjustedConfidence = Math.min(1.0, Math.max(0.0, raw.confidence() - lagPenalty + multiSignalBonus));
        if (adjustedConfidence < minConfidence) {
            return CheckResult.PASS;
        }
        double adjustedSeverity = raw.severity() * severityScale * (adjustedConfidence / Math.max(0.01, raw.confidence()));
        String explained = String.format(
                Locale.ROOT,
                "%s | conf=%.2f (raw=%.2f, lag=-%.2f, indep=+%.2f, %df/%ds)",
                raw.evidence(),
                adjustedConfidence,
                raw.confidence(),
                lagPenalty,
                multiSignalBonus,
                familyCount,
                signalCount
        );
        return CheckResult.flag(adjustedConfidence, adjustedSeverity, explained);
    }
}
