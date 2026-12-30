package com.narostudios.perfectanticheat.core.network;

/**
 * Tracks smoothed RTT and jitter per player from server-authoritative KeepAlive/Ping ACKs.
 */
public final class LatencyCompensator {
    private double smoothedRttMs = 50.0;
    private double jitterMs = 5.0;

    public void recordSample(double rttMs) {
        if (!Double.isFinite(rttMs) || rttMs < 0.0 || rttMs > 10_000.0) {
            return;
        }
        double delta = Math.abs(rttMs - smoothedRttMs);
        jitterMs = jitterMs * 0.75 + delta * 0.25;
        smoothedRttMs = smoothedRttMs * 0.8 + rttMs * 0.2;
    }

    public double estimatedRttMs() {
        return smoothedRttMs;
    }

    public double jitterMs() {
        return jitterMs;
    }

    /**
     * Extra movement/reach tolerance derived from RTT and jitter, bounded by maxCompensationMs.
     */
    public double reachTolerance(double maxCompensationMs) {
        double effective = Math.min(smoothedRttMs + jitterMs * 2.0, maxCompensationMs);
        return effective * 0.0012;
    }
}
