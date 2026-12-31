package com.narostudios.perfectanticheat.core.checks.network;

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
 * Detects Blink / FakeLag (sustained movement silence > 450ms followed by a rapid burst of >= 5
 * movement packets in < 30ms with large displacement) and Backtrack (attacking during anomalous RTT jumps).
 */
public final class FakeLagAndBlinkCheck implements Check {
    private static final double SILENCE_THRESHOLD_MS = 450.0;
    private static final double BURST_PACKET_DT_MS = 30.0;
    private static final int MIN_BURST_PACKETS = 5;
    private static final double MIN_BURST_DISPLACEMENT = 1.5;

    private static final class FakeLagState {
        long lastMovementNanos;
        boolean sawSilence;
        double silenceGapMs;
        double silenceStartX;
        double silenceStartZ;
        int rapidBurstCount;
        long burstStartNanos;
        double baselineRttMs = -1.0;
        int backtrackStreak;
    }

    private final Map<UUID, FakeLagState> states = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "Network.FakeLagAndBlink";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.NETWORK;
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
        FakeLagState state = states.computeIfAbsent(current.playerId(), id -> new FakeLagState());

        synchronized (state) {
            if (isMovementPacket(current.type())) {
                if (state.lastMovementNanos == 0L) {
                    state.lastMovementNanos = current.timestampNanos();
                    return CheckResult.PASS;
                }

                double dtMs = (current.timestampNanos() - state.lastMovementNanos) / 1_000_000.0;
                state.lastMovementNanos = current.timestampNanos();

                if (dtMs > SILENCE_THRESHOLD_MS) {
                    state.sawSilence = true;
                    state.silenceGapMs = dtMs;
                    state.silenceStartX = previous != null ? previous.x() : current.x();
                    state.silenceStartZ = previous != null ? previous.z() : current.z();
                    state.rapidBurstCount = 1;
                    state.burstStartNanos = current.timestampNanos();
                } else if (state.sawSilence) {
                    if (dtMs >= 0.0 && dtMs < BURST_PACKET_DT_MS) {
                        state.rapidBurstCount++;
                        double burstWindowMs = (current.timestampNanos() - state.burstStartNanos) / 1_000_000.0;
                        double totalDisp = Math.hypot(current.x() - state.silenceStartX, current.z() - state.silenceStartZ);
                        if (state.rapidBurstCount >= MIN_BURST_PACKETS
                                && burstWindowMs < 150.0
                                && totalDisp > MIN_BURST_DISPLACEMENT) {
                            int count = state.rapidBurstCount;
                            double gap = state.silenceGapMs;
                            state.sawSilence = false;
                            state.rapidBurstCount = 0;
                            return CheckResult.flag(
                                    0.90,
                                    1.3,
                                    String.format("blink_fakelag_burst count=%d gap_ms=%.1f disp=%.2f",
                                            count, gap, totalDisp)
                            );
                        }
                    } else {
                        state.sawSilence = false;
                        state.rapidBurstCount = 0;
                    }
                }
                return CheckResult.PASS;
            }

            if (current.type() == PacketType.ATTACK_ENTITY) {
                if (state.baselineRttMs < 0.0) {
                    state.baselineRttMs = estimatedRttMs;
                    return CheckResult.PASS;
                }
                double rttJump = estimatedRttMs - state.baselineRttMs;
                if (rttJump > 40.0 && estimatedRttMs > state.baselineRttMs * 1.6) {
                    state.backtrackStreak++;
                    if (state.backtrackStreak >= 2 || rttJump > 90.0) {
                        return CheckResult.flag(
                                0.86,
                                1.15,
                                String.format("backtrack_rtt_jump=%.1fms baseline=%.1fms streak=%d",
                                        rttJump, state.baselineRttMs, state.backtrackStreak)
                        );
                    }
                } else {
                    state.backtrackStreak = Math.max(0, state.backtrackStreak - 1);
                    state.baselineRttMs = state.baselineRttMs * 0.9 + estimatedRttMs * 0.1;
                }
            }

            return CheckResult.PASS;
        }
    }

    private static boolean isMovementPacket(PacketType type) {
        return type == PacketType.POSITION
                || type == PacketType.POSITION_LOOK
                || type == PacketType.LOOK
                || type == PacketType.FLYING;
    }
}
