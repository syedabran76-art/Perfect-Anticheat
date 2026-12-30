package com.narostudios.perfectanticheat.core.checks.network;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;

/**
 * Detects sustained client-side timer acceleration (excessive movement frames in < 10ms intervals).
 */
public final class TimingAnomalyCheck implements Check {
    @Override
    public String name() {
        return "Network.TimingAnomaly";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.NETWORK;
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        if (previous == null) {
            return CheckResult.PASS;
        }
        if (current.type() != PacketType.POSITION && current.type() != PacketType.POSITION_LOOK) {
            return CheckResult.PASS;
        }
        long dtNanos = current.timestampNanos() - previous.timestampNanos();
        if (dtNanos >= 0 && dtNanos < 5_000_000L && estimatedRttMs < 150.0) {
            return CheckResult.flag(0.76, 0.75, String.format("rapid_movement_dt_ms=%.2f", dtNanos / 1_000_000.0));
        }
        return CheckResult.PASS;
    }
}
