package com.narostudios.perfectanticheat.core.violation;

import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;

/**
 * Dampens weak single signals during high jitter or low TPS and requires correlated confidence.
 */
public final class EvidenceCorrelator {

    public CheckResult correlate(CheckResult raw, double rttMs, double jitterMs, EnvironmentContext env, double minConfidence) {
        if (!raw.flagged()) {
            return CheckResult.PASS;
        }
        double penalty = 0.0;
        if (jitterMs > 40.0) {
            penalty += Math.min(0.18, (jitterMs - 40.0) * 0.002);
        }
        if (env.serverTps() < 18.0) {
            penalty += Math.min(0.20, (18.0 - env.serverTps()) * 0.025);
        }
        if (rttMs > 250.0) {
            penalty += 0.06;
        }

        double adjustedConfidence = Math.max(0.0, raw.confidence() - penalty);
        if (adjustedConfidence < minConfidence) {
            return CheckResult.PASS;
        }
        double adjustedSeverity = raw.severity() * (adjustedConfidence / Math.max(0.01, raw.confidence()));
        return CheckResult.flag(adjustedConfidence, adjustedSeverity, raw.evidence());
    }
}
