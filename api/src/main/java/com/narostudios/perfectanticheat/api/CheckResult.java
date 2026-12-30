package com.narostudios.perfectanticheat.api;

import java.util.Objects;

/**
 * Immutable outcome produced by a detection check evaluation.
 *
 * @param flagged whether anomalous behavior was detected
 * @param confidence normalized confidence in [0.0, 1.0]
 * @param severity violation weight added when flagged
 * @param evidence concise diagnostic evidence (never contains secrets)
 */
public record CheckResult(boolean flagged, double confidence, double severity, String evidence) {

    public static final CheckResult PASS = new CheckResult(false, 0.0, 0.0, "");

    public CheckResult {
        if (!Double.isFinite(confidence) || confidence < 0.0 || confidence > 1.0) {
            throw new IllegalArgumentException("confidence must be finite in [0.0, 1.0]");
        }
        if (!Double.isFinite(severity) || severity < 0.0) {
            throw new IllegalArgumentException("severity must be finite >= 0.0");
        }
        evidence = Objects.requireNonNullElse(evidence, "");
    }

    public static CheckResult flag(double confidence, double severity, String evidence) {
        return new CheckResult(true, confidence, severity, evidence);
    }
}
