package com.narostudios.perfectanticheat.core.checks.player;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.combat.CombatAnalyzer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Evaluates Scaffold, Tower, FastPlace, FastBreak, and invalid inventory-while-moving action indicators.
 */
public final class PlayerActionCheck implements Check {
    private static final class ActionState {
        long lastPlaceNanos;
        int fastPlaceStreak;
        long lastDigNanos;
        int fastDigStreak;
        int scaffoldBridgeStreak;
        int scaffoldSnapStreak;
        long lastInvClickNanos;
        int rapidInvClickStreak;
        long lastOffhandSwapNanos;
        int rapidOffhandSwapStreak;
    }

    private final CombatAnalyzer analyzer = new CombatAnalyzer();
    private final Map<UUID, ActionState> states = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "PlayerAction.ScaffoldAndInventory";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.PLAYER_ACTION;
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
        ActionState state = states.computeIfAbsent(current.playerId(), id -> new ActionState());

        synchronized (state) {
            if (current.type() == PacketType.BLOCK_PLACE) {
                if (current.pitch() < -85.0f && !current.onGround()) {
                    return CheckResult.flag(0.72, 0.8, "tower_or_scaffold_angle_anomaly");
                }

                long dtPlaceMs = state.lastPlaceNanos > 0L
                        ? (current.timestampNanos() - state.lastPlaceNanos) / 1_000_000L
                        : Long.MAX_VALUE;
                state.lastPlaceNanos = current.timestampNanos();
                if (dtPlaceMs >= 0L && dtPlaceMs < 42L) {
                    state.fastPlaceStreak++;
                    if (state.fastPlaceStreak >= 4) {
                        return CheckResult.flag(
                                0.86,
                                1.1,
                                String.format("fastplace_dt_ms=%d streak=%d", dtPlaceMs, state.fastPlaceStreak)
                        );
                    }
                } else {
                    state.fastPlaceStreak = 0;
                }

                if (previous != null) {
                    double move = Math.hypot(current.x() - previous.x(), current.z() - previous.z());
                    if (current.pitch() > 75.0f && move > 0.25 && !current.onGround()) {
                        state.scaffoldBridgeStreak++;
                        if (state.scaffoldBridgeStreak >= 3) {
                            return CheckResult.flag(
                                    0.84,
                                    1.0,
                                    String.format("scaffold_bridge_xz=%.3f pitch=%.1f streak=%d",
                                            move, current.pitch(), state.scaffoldBridgeStreak)
                            );
                        }
                    } else {
                        state.scaffoldBridgeStreak = Math.max(0, state.scaffoldBridgeStreak - 1);
                    }

                    float dyaw = analyzer.yawDelta(current, previous);
                    if (dyaw > 110.0f) {
                        state.scaffoldSnapStreak++;
                        if (state.scaffoldSnapStreak >= 2) {
                            return CheckResult.flag(
                                    0.82,
                                    0.95,
                                    String.format("scaffold_snap_yaw=%.1f streak=%d", dyaw, state.scaffoldSnapStreak)
                            );
                        }
                    } else {
                        state.scaffoldSnapStreak = Math.max(0, state.scaffoldSnapStreak - 1);
                    }
                }
            }

            if (current.type() == PacketType.BLOCK_DIG) {
                long dtDigMs = state.lastDigNanos > 0L
                        ? (current.timestampNanos() - state.lastDigNanos) / 1_000_000L
                        : Long.MAX_VALUE;
                state.lastDigNanos = current.timestampNanos();
                if (dtDigMs >= 0L && dtDigMs < 35L) {
                    state.fastDigStreak++;
                    if (state.fastDigStreak >= 4) {
                        return CheckResult.flag(
                                0.85,
                                1.05,
                                String.format("fastbreak_dt_ms=%d streak=%d", dtDigMs, state.fastDigStreak)
                        );
                    }
                } else {
                    state.fastDigStreak = 0;
                }
            }

            if (current.type() == PacketType.INVENTORY_CLICK) {
                long dtClickMs = state.lastInvClickNanos > 0L
                        ? (current.timestampNanos() - state.lastInvClickNanos) / 1_000_000L
                        : Long.MAX_VALUE;
                state.lastInvClickNanos = current.timestampNanos();
                if (dtClickMs >= 0L && dtClickMs < 45L) {
                    state.rapidInvClickStreak++;
                    if (state.rapidInvClickStreak >= 4) {
                        return CheckResult.flag(
                                0.88,
                                1.15,
                                String.format("cheststealer_autototem_click_dt_ms=%d streak=%d",
                                        dtClickMs, state.rapidInvClickStreak)
                        );
                    }
                } else {
                    state.rapidInvClickStreak = 0;
                }

                if (previous != null && !safeEnv.knockbackGrace() && !safeEnv.onIce() && !safeEnv.onSlime()) {
                    double move = Math.hypot(current.x() - previous.x(), current.z() - previous.z());
                    if (move > 0.25) {
                        return CheckResult.flag(0.84, 1.0, String.format("inventory_move_xz=%.3f", move));
                    }
                }
            }

            if (current.type() == PacketType.OFFHAND_SWAP) {
                long dtSwapMs = state.lastOffhandSwapNanos > 0L
                        ? (current.timestampNanos() - state.lastOffhandSwapNanos) / 1_000_000L
                        : Long.MAX_VALUE;
                long dtFromInvClickMs = state.lastInvClickNanos > 0L
                        ? (current.timestampNanos() - state.lastInvClickNanos) / 1_000_000L
                        : Long.MAX_VALUE;
                state.lastOffhandSwapNanos = current.timestampNanos();
                if ((dtSwapMs >= 0L && dtSwapMs < 50L) || (dtFromInvClickMs >= 0L && dtFromInvClickMs < 50L)) {
                    state.rapidOffhandSwapStreak++;
                    if (state.rapidOffhandSwapStreak >= 2) {
                        long reportedDt = Math.min(dtSwapMs, dtFromInvClickMs);
                        return CheckResult.flag(
                                0.90,
                                1.2,
                                String.format("autototem_offhand_swap_dt_ms=%d streak=%d",
                                        reportedDt, state.rapidOffhandSwapStreak)
                        );
                    }
                } else {
                    state.rapidOffhandSwapStreak = Math.max(0, state.rapidOffhandSwapStreak - 1);
                }
            }

            if (previous != null
                    && current.type() == PacketType.INVENTORY_ACTION
                    && !safeEnv.knockbackGrace()
                    && !safeEnv.onIce()
                    && !safeEnv.onSlime()) {
                double move = Math.hypot(current.x() - previous.x(), current.z() - previous.z());
                if (move > 0.25) {
                    return CheckResult.flag(0.84, 1.0, String.format("inventory_move_xz=%.3f", move));
                }
            }
            return CheckResult.PASS;
        }
    }
}
