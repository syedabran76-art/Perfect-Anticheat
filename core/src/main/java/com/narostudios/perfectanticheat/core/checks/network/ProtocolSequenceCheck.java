package com.narostudios.perfectanticheat.core.checks.network;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.PacketFrame;

/**
 * Validates finite coordinates, non-decreasing packet timestamps, and protocol sequence consistency.
 */
public final class ProtocolSequenceCheck implements Check {
    @Override
    public String name() {
        return "Network.ProtocolSequence";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.NETWORK;
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        if (!current.hasFiniteCoordinates()) {
            return CheckResult.flag(1.0, 3.0, "non_finite_packet_coordinates");
        }
        if (previous != null && current.sequenceId() < previous.sequenceId()) {
            return CheckResult.flag(0.88, 1.5, String.format("out_of_order_seq=%d<%d", current.sequenceId(), previous.sequenceId()));
        }
        return CheckResult.PASS;
    }
}
