package com.narostudios.perfectanticheat.core.checks.player;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;

/**
 * Evaluates Scaffold, Tower, and invalid inventory-while-sprinting action indicators.
 */
public final class PlayerActionCheck implements Check {
    @Override
    public String name() {
        return "PlayerAction.ScaffoldAndInventory";
    }

    @Override
    public CheckCategory category() {
        return CheckCategory.PLAYER_ACTION;
    }

    @Override
    public CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs) {
        if (previous == null) {
            return CheckResult.PASS;
        }
        if (current.type() == PacketType.BLOCK_PLACE && current.pitch() < -85.0f && !current.onGround()) {
            return CheckResult.flag(0.72, 0.8, "tower_or_scaffold_angle_anomaly");
        }
        if (current.type() == PacketType.INVENTORY_ACTION) {
            double move = Math.hypot(current.x() - previous.x(), current.z() - previous.z());
            if (move > 0.25) {
                return CheckResult.flag(0.84, 1.0, String.format("inventory_move_xz=%.3f", move));
            }
        }
        return CheckResult.PASS;
    }
}
