package com.narostudios.perfectanticheat.core.checks.movement;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;
import com.narostudios.perfectanticheat.core.physics.MovementPredictor;

/**
 * Detects horizontal movement exceeding vanilla sprint-jump envelope with latency compensation.
 */
public final class SpeedCheck implements Check {
    private final AnticheatConfig config;
    private final MovementPredictor predictor = new MovementPredictor();

    public SpeedCheck(AnticheatConfig config) {
        this.config = config;
    }

    @Override
    public String name() {
        return "Movement.Speed";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.MOVEMENT;
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        if (previous == null || current.gliding()) {
            return CheckResult.PASS;
        }
        if (current.type() != PacketType.POSITION && current.type() != PacketType.POSITION_LOOK) {
            return CheckResult.PASS;
        }
        double dist = predictor.horizontalDistance(current, previous);
        double latencyGrace = Math.min(estimatedRttMs, config.maxLatencyCompensationMs()) * 0.0008;
        double limit = config.maxHorizontalSpeedPerTick() + latencyGrace;
        if (dist > limit) {
            double ratio = dist / limit;
            double confidence = Math.min(0.99, 0.6 + (ratio - 1.0) * 0.5);
            return CheckResult.flag(confidence, 1.25, String.format("xz=%.3f limit=%.3f", dist, limit));
        }
        return CheckResult.PASS;
    }
}
