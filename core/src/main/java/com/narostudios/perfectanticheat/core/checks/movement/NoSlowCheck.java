package com.narostudios.perfectanticheat.core.checks.movement;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.physics.MovementPredictor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects sustained full-speed movement while actively using an item (food, bow, shield, potion)
 * without legitimate speed/ice/knockback/gliding modifiers.
 */
public final class NoSlowCheck implements Check {
    private static final long USE_ITEM_TIMEOUT_NANOS = 1_800_000_000L;
    private static final double NOSLOW_MAX_SPEED = 0.21;

    private static final class NoSlowState {
        boolean usingItem;
        long useStartNanos;
        int streak;
    }

    private final MovementPredictor predictor = new MovementPredictor();
    private final Map<UUID, NoSlowState> states = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "Movement.NoSlow";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.MOVEMENT;
    }

    @Override
    public void removePlayer(UUID playerId) {
        if (playerId != null) {
            states.remove(playerId);
        }
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        return evaluate(current, previous, estimatedRttMs, EnvironmentContext.NORMAL);
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs, EnvironmentContext env) {
        NoSlowState state = states.computeIfAbsent(current.playerId(), id -> new NoSlowState());
        PacketType type = current.type();
        if (type == PacketType.USE_ITEM) {
            state.usingItem = true;
            state.useStartNanos = current.timestampNanos();
            state.streak = 0;
            return CheckResult.PASS;
        }
        if (type == PacketType.HELD_ITEM_SLOT || type == PacketType.BLOCK_DIG || type == PacketType.INVENTORY_CLICK) {
            state.usingItem = false;
            state.streak = 0;
            return CheckResult.PASS;
        }
        if (!state.usingItem || previous == null
                || (type != PacketType.POSITION && type != PacketType.POSITION_LOOK)) {
            return CheckResult.PASS;
        }
        if (current.timestampNanos() - state.useStartNanos > USE_ITEM_TIMEOUT_NANOS) {
            state.usingItem = false;
            state.streak = 0;
            return CheckResult.PASS;
        }

        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        if (safeEnv.joinOrTeleportGrace() || safeEnv.knockbackGrace() || current.gliding() || current.inLiquid()
                || safeEnv.onIce() || safeEnv.onSlime()) {
            state.streak = 0;
            return CheckResult.PASS;
        }

        double horiz = predictor.horizontalDistance(current, previous);
        double limit = NOSLOW_MAX_SPEED * safeEnv.tpsToleranceFactor() + (safeEnv.hasSpeedEffect() ? 0.08 : 0.0);
        if (horiz > limit) {
            state.streak++;
            if (state.streak >= 4) {
                double vlDelta = Math.min(2.0, (horiz - limit) * 6.0);
                double confidence = Math.min(0.95, 0.60 + state.streak * 0.06);
                return CheckResult.flag(confidence, vlDelta,
                        String.format("item-use speed=%.3f limit=%.3f streak=%d", horiz, limit, state.streak));
            }
        } else {
            state.streak = Math.max(0, state.streak - 1);
        }
        return CheckResult.PASS;
    }
}
