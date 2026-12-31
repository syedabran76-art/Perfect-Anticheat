package com.narostudios.perfectanticheat.core.checks.network;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;

/**
 * BadPackets & protocol integrity check: validates finite coordinates, pitch bounds,
 * non-decreasing timestamps, sequence consistency, and valid attack target distances.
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
        if (current.pitch() < -90.05f || current.pitch() > 90.05f) {
            return CheckResult.flag(1.0, 2.5, String.format("invalid_pitch=%.2f", current.pitch()));
        }
        if (current.type() == PacketType.ATTACK_ENTITY
                && (!Double.isFinite(current.targetDistance()) || current.targetDistance() < 0.0)) {
            return CheckResult.flag(0.95, 1.5, String.format("invalid_attack_distance=%.3f", current.targetDistance()));
        }
        if (previous != null && isOrderedInboundFrame(current.type()) && isOrderedInboundFrame(previous.type())) {
            if (current.sequenceId() < previous.sequenceId()) {
                return CheckResult.flag(0.88, 1.5,
                        String.format("out_of_order_seq=%d<%d", current.sequenceId(), previous.sequenceId()));
            }
            if (current.timestampNanos() < previous.timestampNanos()) {
                return CheckResult.flag(0.85, 1.2,
                        String.format("decreasing_timestamp=%d<%d", current.timestampNanos(), previous.timestampNanos()));
            }
        }
        return CheckResult.PASS;
    }

    private static boolean isOrderedInboundFrame(PacketType type) {
        return type != PacketType.KEEP_ALIVE_ACK
                && type != PacketType.PING_ACK
                && type != PacketType.SERVER_VELOCITY;
    }
}
