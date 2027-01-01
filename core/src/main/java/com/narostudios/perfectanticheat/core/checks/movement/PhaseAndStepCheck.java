package com.narostudios.perfectanticheat.core.checks.movement;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.physics.MovementPredictor;
import com.narostudios.perfectanticheat.core.state.PlayerStateEngine;
import com.narostudios.perfectanticheat.core.world.CompensatedWorld;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects impossible step-up heights (> 0.60 blocks) and solid-block phasing against the player's
 * replicated {@link CompensatedWorld}. Immediately passes whenever replicated chunks are incomplete.
 */
public final class PhaseAndStepCheck implements Check {
    private static final double PLAYER_HALF_WIDTH = 0.25;
    private static final double PLAYER_HEIGHT = 1.80;

    private final PlayerStateEngine stateEngine;
    private final MovementPredictor predictor = new MovementPredictor();
    private final Map<UUID, Integer> phaseStreaks = new ConcurrentHashMap<>();

    public PhaseAndStepCheck(PlayerStateEngine stateEngine) {
        this.stateEngine = stateEngine;
    }

    @Override
    public String name() {
        return "Movement.PhaseAndStep";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.MOVEMENT;
    }

    @Override
    public void removePlayer(UUID playerId) {
        if (playerId != null) {
            phaseStreaks.remove(playerId);
        }
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        return evaluate(current, previous, estimatedRttMs, EnvironmentContext.NORMAL);
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs, EnvironmentContext env) {
        if (previous == null || (current.type() != PacketType.POSITION && current.type() != PacketType.POSITION_LOOK)) {
            return CheckResult.PASS;
        }
        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        if (safeEnv.joinOrTeleportGrace() || safeEnv.knockbackGrace() || current.gliding() || current.inLiquid()) {
            phaseStreaks.put(current.playerId(), 0);
            return CheckResult.PASS;
        }

        PlayerStateEngine.PlayerState playerState = stateEngine.getOrCreate(current.playerId());
        CompensatedWorld.WorldSample sample = playerState.world()
                .sampleCollision(current.x(), current.y(), current.z(), PLAYER_HALF_WIDTH, PLAYER_HEIGHT);

        // Unloaded-chunk safety: never punish on incomplete replicated world state.
        if (sample.incomplete()) {
            phaseStreaks.put(current.playerId(), 0);
            return CheckResult.PASS;
        }

        double dy = current.y() - previous.y();
        double horiz = predictor.horizontalDistance(current, previous);

        // Step check: grounded step-up above vanilla 0.60 block height without slime/piston/jump-boost
        if (previous.onGround() && current.onGround() && dy > MovementPredictor.STEP_HEIGHT + 0.05
                && !sample.onSlime() && !sample.nearPiston() && !safeEnv.onSlime()) {
            double vlDelta = Math.min(2.5, (dy - MovementPredictor.STEP_HEIGHT) * 2.5);
            double confidence = Math.min(0.95, 0.70 + (dy - MovementPredictor.STEP_HEIGHT) * 0.25);
            return CheckResult.flag(confidence, vlDelta,
                    String.format("invalid step dy=%.3f max=%.2f", dy, MovementPredictor.STEP_HEIGHT));
        }

        // Phase check: moving horizontally into a confirmed solid block in replicated world
        if (horiz > 0.08 && sample.collision().horizontallyCollided() && !sample.nearPiston()) {
            int streak = phaseStreaks.getOrDefault(current.playerId(), 0) + 1;
            phaseStreaks.put(current.playerId(), streak);
            if (streak >= 2) {
                double confidence = Math.min(0.95, 0.65 + streak * 0.08);
                return CheckResult.flag(confidence, 1.25,
                        String.format("solid-block phase horiz=%.3f streak=%d", horiz, streak));
            }
        } else {
            phaseStreaks.put(current.playerId(), 0);
        }
        return CheckResult.PASS;
    }
}
