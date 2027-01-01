package com.narostudios.perfectanticheat.core.physics;

import com.narostudios.perfectanticheat.api.CollisionContext;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;

/**
 * Collision-aware, version-aware Minecraft Java/Bedrock movement predictor.
 * Evaluates multiple legitimate candidate trajectories instead of single fixed thresholds.
 */
public final class MovementPredictor {
    public static final double GRAVITY = 0.08;
    public static final double VERTICAL_DRAG = 0.98;
    public static final double JUMP_VELOCITY = 0.42;
    public static final double STEP_HEIGHT = 0.60;
    public static final double POSITION_COMPRESSION_UNCERTAINTY = 0.03;

    public double predictNextDeltaY(double previousDeltaY, boolean wasOnGround, boolean inLiquid) {
        if (inLiquid) {
            return previousDeltaY * 0.8 - 0.02;
        }
        if (wasOnGround) {
            return 0.0;
        }
        return (previousDeltaY - GRAVITY) * VERTICAL_DRAG;
    }

    /**
     * Evaluates multiple legitimate vertical physics hypotheses (gravity, 0.03 compression uncertainty,
     * ceiling clamp, step-up, cobweb, honey slide, liquid swim, knockback, ground support) and returns
     * the minimum absolute residual |actualDy - candidateDy|.
     */
    public double minVerticalResidual(
            double actualDy,
            double previousDeltaY,
            boolean wasOnGround,
            boolean inLiquid,
            EnvironmentContext env
    ) {
        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        CollisionContext col = safeEnv.collision();

        double best = Math.abs(actualDy - predictNextDeltaY(previousDeltaY, wasOnGround, inLiquid));

        // 0.03-block position compression / client tick quantization uncertainty on grounded or active motion
        if (wasOnGround && Math.abs(actualDy) <= POSITION_COMPRESSION_UNCERTAINTY) {
            best = Math.min(best, 0.0);
        } else if (Math.abs(actualDy) > 0.01) {
            best = Math.max(0.0, best - POSITION_COMPRESSION_UNCERTAINTY);
        }

        if (wasOnGround && col.groundSupported()) {
            best = Math.min(best, Math.abs(actualDy));
        }
        if (safeEnv.knockbackGrace()) {
            best = 0.0;
        }
        if (col.headBlocked()) {
            // Head-hitter ceiling bonk clamps upward velocity to <= 0 and accelerates downward
            if (actualDy <= 0.02 && actualDy >= -0.10) {
                best = 0.0;
            }
            best = Math.min(best, Math.abs(actualDy - (-GRAVITY * VERTICAL_DRAG)));
        }
        if (col.horizontallyCollided() && wasOnGround && actualDy >= 0.0 && actualDy <= STEP_HEIGHT + 0.02) {
            best = 0.0;
        }
        if (col.inCobweb()) {
            best = Math.min(best, Math.abs(actualDy - (previousDeltaY * 0.05)));
            if (actualDy >= -0.08 && actualDy <= 0.06) {
                best = 0.0;
            }
        }
        if (col.onHoney()) {
            if (actualDy >= -0.13 && actualDy <= 0.02) {
                best = 0.0;
            }
            best = Math.min(best, Math.abs(actualDy - (previousDeltaY * 0.4)));
        }
        if (inLiquid && actualDy >= -0.25 && actualDy <= 0.45) {
            best = 0.0;
        }
        if (safeEnv.isLegacy18Client() && Math.abs(actualDy - (previousDeltaY - GRAVITY) * VERTICAL_DRAG) < 0.02) {
            best = 0.0;
        }
        return best;
    }

    public double maxHorizontalEnvelope(double baseLimit, EnvironmentContext env, double rttMs, double maxRttMs) {
        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        CollisionContext col = safeEnv.collision();

        double envFactor = 1.0;
        if (safeEnv.onIce()) {
            envFactor *= 1.45;
        }
        if (safeEnv.onSlime()) {
            envFactor *= 1.25;
        }
        if (col.headBlocked()) {
            // Head-hitter sprint jumping preserves higher horizontal burst velocity
            envFactor *= 1.22;
        }
        if (col.onSoulSand()) {
            // Soul Speed III enchantment compatibility
            envFactor *= 1.30;
        }
        if (col.inCobweb()) {
            envFactor *= 0.65;
        } else if (col.onHoney()) {
            envFactor *= 0.85;
        }
        if (safeEnv.hasSpeedEffect()) {
            envFactor *= 1.40;
        }
        if (safeEnv.knockbackGrace()) {
            envFactor *= 1.85;
        }
        double latencyGrace = Math.min(rttMs, maxRttMs) * 0.0008;
        double versionGrace = (safeEnv.isPre121Client() || safeEnv.isLegacy18Client()) ? 0.04 : 0.0;
        double bedrockGrace = safeEnv.bedrockClient() ? 0.05 : 0.0;
        return (baseLimit * envFactor * safeEnv.tpsToleranceFactor()) + latencyGrace + versionGrace + bedrockGrace;
    }

    public double horizontalDistance(PacketFrame current, PacketFrame previous) {
        double dx = current.x() - previous.x();
        double dz = current.z() - previous.z();
        return Math.hypot(dx, dz);
    }

    public double verticalDelta(PacketFrame current, PacketFrame previous) {
        return current.y() - previous.y();
    }
}
