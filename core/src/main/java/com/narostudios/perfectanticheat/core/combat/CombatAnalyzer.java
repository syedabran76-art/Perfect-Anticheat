package com.narostudios.perfectanticheat.core.combat;

import com.narostudios.perfectanticheat.api.PacketFrame;

/**
 * Computes combat geometry, rotation deltas, and click cadence indicators.
 */
public final class CombatAnalyzer {

    public float yawDelta(PacketFrame current, PacketFrame previous) {
        float raw = Math.abs(current.yaw() - previous.yaw()) % 360.0f;
        return raw > 180.0f ? 360.0f - raw : raw;
    }

    public float pitchDelta(PacketFrame current, PacketFrame previous) {
        return Math.abs(current.pitch() - previous.pitch());
    }

    public boolean isValidPitch(float pitch) {
        return Float.isFinite(pitch) && pitch >= -90.0f && pitch <= 90.0f;
    }

    /**
     * Detects suspiciously constant non-zero rotation steps indicative of synthetic aim smoothing.
     */
    public boolean isSyntheticConstantRotation(float dyaw, float dpitch, float prevDyaw) {
        return dyaw > 2.5f && Math.abs(dyaw - prevDyaw) < 0.0005f && dpitch < 0.001f;
    }
}
