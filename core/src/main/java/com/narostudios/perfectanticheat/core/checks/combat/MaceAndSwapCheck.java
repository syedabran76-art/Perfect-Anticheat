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
 * Detects AttributeSwap / AutoMaceSwap (< 30ms hotbar-swap -> attack -> swap-back cycles)
 * and MaceDMG (heavy smash/crit claim without legitimate preceding fall distance, respecting Wind Charge / slime / KB grace).
 */
public final class MaceAndSwapCheck implements Check {
    private static final long SWAP_CYCLE_WINDOW_NANOS = 30_000_000L;

    private static final class MaceSwapState {
        long lastSlotSwapNanos;
        boolean pendingSwapBack;
        int attributeSwapStreak;
        boolean initializedPos;
        double peakAirY;
        double maxFallDistance;
        int maceDmgStreak;
    }

    private final Map<UUID, MaceSwapState> states = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "Combat.MaceAndSwap";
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
        MaceSwapState state = states.computeIfAbsent(current.playerId(), id -> new MaceSwapState());

        synchronized (state) {
            if (!state.initializedPos) {
                state.initializedPos = true;
                state.peakAirY = current.y();
            }

            if (current.type() == PacketType.POSITION
                    || current.type() == PacketType.POSITION_LOOK
                    || current.type() == PacketType.FLYING) {
                if (current.onGround() || current.inLiquid() || current.gliding() || safeEnv.onClimbable()) {
                    state.peakAirY = current.y();
                    state.maxFallDistance = 0.0;
                } else {
                    if (current.y() > state.peakAirY) {
                        state.peakAirY = current.y();
                    }
                    double fallDist = Math.max(0.0, state.peakAirY - current.y());
                    state.maxFallDistance = Math.max(state.maxFallDistance, fallDist);
                }
                return CheckResult.PASS;
            }

            if (current.type() == PacketType.HELD_ITEM_SLOT) {
                long dtNanos = current.timestampNanos() - state.lastSlotSwapNanos;
                if (state.pendingSwapBack && state.lastSlotSwapNanos > 0L
                        && dtNanos >= 0L && dtNanos < SWAP_CYCLE_WINDOW_NANOS) {
                    state.attributeSwapStreak++;
                    state.pendingSwapBack = false;
                    if (state.attributeSwapStreak >= 2) {
                        return CheckResult.flag(
                                0.90,
                                1.25,
                                String.format("attribute_swap_cycle_ms=%.2f streak=%d",
                                        dtNanos / 1_000_000.0, state.attributeSwapStreak)
                        );
                    }
                } else {
                    state.lastSlotSwapNanos = current.timestampNanos();
                    state.pendingSwapBack = false;
                }
                return CheckResult.PASS;
            }

            if (current.type() == PacketType.ATTACK_ENTITY) {
                long dtSinceSwap = current.timestampNanos() - state.lastSlotSwapNanos;
                if (state.lastSlotSwapNanos > 0L && dtSinceSwap >= 0L && dtSinceSwap < SWAP_CYCLE_WINDOW_NANOS) {
                    state.pendingSwapBack = true;
                } else {
                    state.pendingSwapBack = false;
                    state.attributeSwapStreak = Math.max(0, state.attributeSwapStreak - 1);
                }

                // MaceDMG: spoofed downward snap or smash claim without legitimate >= 1.5b air fall
                if (previous != null
                        && !safeEnv.knockbackGrace()
                        && !safeEnv.onSlime()
                        && !safeEnv.hasJumpBoost()
                        && !current.gliding()
                        && !current.inLiquid()) {
                    double dy = current.y() - previous.y();
                    boolean spoofedSnap = dy < -0.65 && state.maxFallDistance < 1.5;
                    boolean spoofedSwapSmash = state.pendingSwapBack && !current.onGround()
                            && state.maxFallDistance < 1.5 && dy < -0.15;
                    if (spoofedSnap || spoofedSwapSmash) {
                        state.maceDmgStreak++;
                        if (state.maceDmgStreak >= 2 || dy < -1.2) {
                            return CheckResult.flag(
                                    0.87,
                                    1.2,
                                    String.format("mace_dmg_spoof_fall dy=%.3f fallDist=%.2f streak=%d",
                                            dy, state.maxFallDistance, state.maceDmgStreak)
                            );
                        }
                    } else {
                        state.maceDmgStreak = Math.max(0, state.maceDmgStreak - 1);
                    }
                }
            }

            return CheckResult.PASS;
        }
    }
}
