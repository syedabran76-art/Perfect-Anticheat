package com.narostudios.perfectanticheat.core.checks.combat;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects packet/ground-spoof Criticals (micro-hop or flat-air attacks without a valid jump/fall state).
 */
public final class CriticalsCheck implements Check {
    private static final class CriticalState {
        boolean initialized;
        double lastGroundY;
        double prevY;
        double maxHeightGain;
        int airTicks;
        int microHopStreak;
        int flatAirStreak;
    }

    private final Map<UUID, CriticalState> states = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "Combat.Criticals";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.COMBAT;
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
        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        CriticalState state = states.computeIfAbsent(current.playerId(), id -> new CriticalState());

        synchronized (state) {
            if (!state.initialized) {
                state.initialized = true;
                state.lastGroundY = current.y();
                state.prevY = current.y();
                return CheckResult.PASS;
            }

            if (current.type() == PacketType.POSITION
                    || current.type() == PacketType.POSITION_LOOK
                    || current.type() == PacketType.FLYING) {
                if (current.onGround()
                        || current.inLiquid()
                        || current.gliding()
                        || safeEnv.onClimbable()
                        || safeEnv.onSlime()) {
                    state.airTicks = 0;
                    state.lastGroundY = current.y();
                    state.maxHeightGain = 0.0;
                } else {
                    state.airTicks++;
                    state.maxHeightGain = Math.max(state.maxHeightGain, current.y() - state.lastGroundY);
                    if (state.maxHeightGain >= 0.25) {
                        state.microHopStreak = 0;
                        state.flatAirStreak = 0;
                    }
                }
                state.prevY = current.y();
                return CheckResult.PASS;
            }

            if (current.type() == PacketType.ATTACK_ENTITY) {
                if (current.onGround()
                        || current.inLiquid()
                        || current.gliding()
                        || safeEnv.onClimbable()
                        || safeEnv.onSlime()
                        || safeEnv.knockbackGrace()) {
                    state.microHopStreak = Math.max(0, state.microHopStreak - 1);
                    state.flatAirStreak = Math.max(0, state.flatAirStreak - 1);
                    return CheckResult.PASS;
                }

                double dy = current.y() - state.prevY;
                if (state.airTicks >= 1
                        && state.airTicks <= 3
                        && state.maxHeightGain > 0.001
                        && state.maxHeightGain < 0.14
                        && dy <= 0.0) {
                    state.microHopStreak++;
                    if (state.microHopStreak >= 2) {
                        return CheckResult.flag(
                                0.87,
                                1.15,
                                String.format("packet_crit_microhop gain=%.4f airTicks=%d streak=%d",
                                        state.maxHeightGain, state.airTicks, state.microHopStreak)
                        );
                    }
                    return CheckResult.PASS;
                }

                if (state.airTicks >= 1
                        && Math.abs(current.y() - state.lastGroundY) < 0.0005
                        && Math.abs(dy) < 0.0001) {
                    state.flatAirStreak++;
                    if (state.flatAirStreak >= 2) {
                        return CheckResult.flag(
                                0.85,
                                1.1,
                                String.format("packet_crit_flat_air airTicks=%d streak=%d",
                                        state.airTicks, state.flatAirStreak)
                        );
                    }
                    return CheckResult.PASS;
                }

                state.microHopStreak = Math.max(0, state.microHopStreak - 1);
                state.flatAirStreak = Math.max(0, state.flatAirStreak - 1);
            }

            return CheckResult.PASS;
        }
    }
}
