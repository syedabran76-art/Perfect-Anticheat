package com.narostudios.perfectanticheat.core.checks.combat;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects abnormal attack cadence, sustained high CPS, and robotic low-variance click intervals
 * (AutoClicker indicators) with 1.8 PvP awareness.
 */
public final class AutoClickerCheck implements Check {
    private static final class ClickState {
        int legacyBurstCount;
        final Deque<Long> recentAttackNanos = new ArrayDeque<>(32);
    }

    private final AnticheatConfig config;
    private final Map<UUID, ClickState> states = new ConcurrentHashMap<>();

    public AutoClickerCheck(AnticheatConfig config) {
        this.config = config;
    }

    @Override
    public String name() {
        return "Combat.AutoClicker";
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
        if (current.type() != PacketType.ATTACK_ENTITY) {
            return CheckResult.PASS;
        }
        EnvironmentContext safeEnv = env != null ? env : EnvironmentContext.NORMAL;
        ClickState state = states.computeIfAbsent(current.playerId(), id -> new ClickState());

        int effectiveMaxCps = safeEnv.isLegacy18Client()
                ? Math.max(22, config.maxClicksPerSecond())
                : Math.max(1, config.maxClicksPerSecond());
        long minIntervalMs = Math.max(15L, 1000L / effectiveMaxCps);

        synchronized (state) {
            long nowNanos = current.timestampNanos();
            state.recentAttackNanos.addLast(nowNanos);
            while (!state.recentAttackNanos.isEmpty()
                    && (nowNanos - state.recentAttackNanos.peekFirst()) > 1_000_000_000L) {
                state.recentAttackNanos.removeFirst();
            }

            if (previous != null && previous.type() == PacketType.ATTACK_ENTITY) {
                long dtMs = (nowNanos - previous.timestampNanos()) / 1_000_000L;
                if (dtMs >= 0 && dtMs < minIntervalMs) {
                    if (safeEnv.isLegacy18Client()) {
                        state.legacyBurstCount++;
                        if (state.legacyBurstCount < 2) {
                            return CheckResult.PASS;
                        }
                    }
                    return CheckResult.flag(0.80, 0.9, String.format("attack_interval_ms=%d min=%d", dtMs, minIntervalMs));
                }
                state.legacyBurstCount = 0;
            } else {
                state.legacyBurstCount = 0;
            }

            int rollingCps = state.recentAttackNanos.size();
            if (rollingCps > effectiveMaxCps + 2) {
                return CheckResult.flag(0.86, 1.0, String.format("rolling_cps=%d max=%d", rollingCps, effectiveMaxCps));
            }

            if (rollingCps >= 12) {
                double[] intervalsMs = new double[rollingCps - 1];
                Long prev = null;
                int idx = 0;
                double sum = 0.0;
                for (Long ts : state.recentAttackNanos) {
                    if (prev != null) {
                        double dt = (ts - prev) / 1_000_000.0;
                        intervalsMs[idx++] = dt;
                        sum += dt;
                    }
                    prev = ts;
                }
                double mean = sum / intervalsMs.length;
                if (mean > 0.0 && mean < 105.0) {
                    double sq = 0.0;
                    for (double v : intervalsMs) {
                        double diff = v - mean;
                        sq += diff * diff;
                    }
                    double stddev = Math.sqrt(sq / intervalsMs.length);
                    if (stddev < 2.0) {
                        return CheckResult.flag(
                                0.84,
                                1.0,
                                String.format("autoclicker_low_variance_stddev=%.2f mean=%.1fms cps=%d",
                                        stddev, mean, rollingCps)
                        );
                    }
                }
            }
        }
        return CheckResult.PASS;
    }
}
