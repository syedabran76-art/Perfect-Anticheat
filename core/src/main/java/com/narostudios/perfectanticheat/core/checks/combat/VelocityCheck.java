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
 * Detects Anti-Knockback / Velocity reduction using server-authoritative velocity packets,
 * latency-compensated verification windows, and multi-event correlation.
 */
public final class VelocityCheck implements Check {
    private static final class VelocityState {
        boolean active;
        double expectedHoriz;
        double expectedVert;
        long expectedAtNanos;
        long windowEndNanos;
        double maxObservedHoriz;
        double maxObservedVert;
        int ticksObserved;
        int noKbStreak;

        void clearActive() {
            active = false;
            expectedHoriz = 0.0;
            expectedVert = 0.0;
            expectedAtNanos = 0L;
            windowEndNanos = 0L;
            maxObservedHoriz = 0.0;
            maxObservedVert = 0.0;
            ticksObserved = 0;
        }
    }

    private final Map<UUID, VelocityState> states = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "Combat.Velocity";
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
        VelocityState state = states.computeIfAbsent(current.playerId(), id -> new VelocityState());

        synchronized (state) {
            if (current.type() == PacketType.SERVER_VELOCITY) {
                double horiz = Math.hypot(current.x(), current.z());
                double vert = current.y();
                if (horiz > 0.15 || vert > 0.12) {
                    long rttNanos = (long) (Math.min(Math.max(0.0, estimatedRttMs), 350.0) * 1_000_000.0);
                    long graceWindowNanos = (long) (450_000_000.0 * safeEnv.tpsToleranceFactor());
                    state.active = true;
                    state.expectedHoriz = horiz;
                    state.expectedVert = vert;
                    state.expectedAtNanos = current.timestampNanos() + rttNanos;
                    state.windowEndNanos = state.expectedAtNanos + graceWindowNanos;
                    state.maxObservedHoriz = 0.0;
                    state.maxObservedVert = 0.0;
                    state.ticksObserved = 0;
                }
                return CheckResult.PASS;
            }

            if (!state.active || previous == null) {
                return CheckResult.PASS;
            }

            if (current.type() != PacketType.POSITION
                    && current.type() != PacketType.POSITION_LOOK
                    && current.type() != PacketType.FLYING) {
                return CheckResult.PASS;
            }

            if (current.inLiquid()
                    || current.gliding()
                    || safeEnv.onClimbable()
                    || safeEnv.onSlime()
                    || safeEnv.serverTps() < 15.0) {
                state.clearActive();
                return CheckResult.PASS;
            }

            if (current.timestampNanos() < state.expectedAtNanos) {
                return CheckResult.PASS;
            }

            double dx = current.x() - previous.x();
            double dz = current.z() - previous.z();
            double dy = current.y() - previous.y();
            state.maxObservedHoriz = Math.max(state.maxObservedHoriz, Math.hypot(dx, dz));
            state.maxObservedVert = Math.max(state.maxObservedVert, dy);
            state.ticksObserved++;

            if (state.ticksObserved < 4 && current.timestampNanos() < state.windowEndNanos) {
                return CheckResult.PASS;
            }

            double horizRatio = state.expectedHoriz > 0.15 ? (state.maxObservedHoriz / state.expectedHoriz) : 1.0;
            double vertRatio = state.expectedVert > 0.12 ? (state.maxObservedVert / state.expectedVert) : 1.0;
            boolean lowHoriz = state.expectedHoriz > 0.15 && horizRatio < 0.25;
            boolean lowVert = state.expectedVert > 0.12 && vertRatio < 0.25;

            double expH = state.expectedHoriz;
            double obsH = state.maxObservedHoriz;
            double expV = state.expectedVert;
            double obsV = state.maxObservedVert;
            state.clearActive();

            if (lowHoriz || lowVert) {
                state.noKbStreak++;
                if (state.noKbStreak >= 2) {
                    double deficit = Math.max(lowHoriz ? (1.0 - horizRatio) : 0.0, lowVert ? (1.0 - vertRatio) : 0.0);
                    double confidence = Math.min(0.96, 0.72 + deficit * 0.24);
                    return CheckResult.flag(
                            confidence,
                            1.3,
                            String.format("kb_ignored obsH=%.3f/expH=%.3f obsV=%.3f/expV=%.3f streak=%d",
                                    obsH, expH, obsV, expV, state.noKbStreak)
                    );
                }
            } else {
                state.noKbStreak = Math.max(0, state.noKbStreak - 1);
            }
            return CheckResult.PASS;
        }
    }
}
