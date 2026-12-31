package com.narostudios.perfectanticheat.core.combat;

import com.narostudios.perfectanticheat.api.PacketFrame;

/**
 * Computes combat geometry, rotation deltas, oscillation, and click cadence indicators.
 */
public final class CombatAnalyzer {

    public float signedYawDelta(PacketFrame current, PacketFrame previous) {
        float diff = (current.yaw() - previous.yaw()) % 360.0f;
        if (diff > 180.0f) {
            diff -= 360.0f;
        } else if (diff < -180.0f) {
            diff += 360.0f;
        }
        return diff;
    }

    public float yawDelta(PacketFrame current, PacketFrame previous) {
        return Math.abs(signedYawDelta(current, previous));
    }

    public float pitchDelta(PacketFrame current, PacketFrame previous) {
        return Math.abs(current.pitch() - previous.pitch());
    }

    public boolean isValidPitch(float pitch) {
        return Float.isFinite(pitch) && pitch >= -90.05f && pitch <= 90.05f;
    }

    /**
     * Detects suspiciously constant non-zero rotation steps indicative of synthetic aim smoothing.
     */
    public boolean isSyntheticConstantRotation(float dyaw, float dpitch, float prevDyaw) {
        return dyaw > 2.5f && Math.abs(dyaw - prevDyaw) < 0.0005f && dpitch < 0.001f;
    }

    /**
     * Detects robotic horizontal tracking with exact zero vertical mouse jitter.
     */
    public boolean isZeroPitchTrack(float dyaw, float dpitch, float currentPitch) {
        return dyaw > 3.5f && dpitch == 0.0f && Math.abs(currentPitch) < 89.5f;
    }
}
