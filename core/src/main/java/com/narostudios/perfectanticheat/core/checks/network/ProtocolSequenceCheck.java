package com.narostudios.perfectanticheat.core.checks.network;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;

/**
 * Genuine protocol integrity check: validates finite coordinates/rotations, valid pitch bounds,
 * and valid attack target distances. Never flags internal event counters, packet arrival order,
 * duplicate/delayed packets, or ViaVersion/modded client timing variations.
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
    public boolean isExperimental() {
        return true;
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        if (!current.hasFiniteCoordinates() || !Float.isFinite(current.yaw()) || !Float.isFinite(current.pitch())) {
            return CheckResult.flag(1.0, 3.0, "non_finite_packet_coordinates");
        }
        if (current.pitch() < -90.05f || current.pitch() > 90.05f) {
            return CheckResult.flag(1.0, 2.5, String.format("invalid_pitch=%.2f", current.pitch()));
        }
        if (current.type() == PacketType.ATTACK_ENTITY
                && (!Double.isFinite(current.targetDistance()) || current.targetDistance() < 0.0)) {
            return CheckResult.flag(0.95, 1.5, String.format("invalid_attack_distance=%.3f", current.targetDistance()));
        }
        return CheckResult.PASS;
    }
}
