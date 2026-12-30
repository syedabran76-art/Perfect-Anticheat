package com.narostudios.perfectanticheat.core;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.checks.combat.CombatCheck;
import com.narostudios.perfectanticheat.core.checks.movement.FlyCheck;
import com.narostudios.perfectanticheat.core.checks.movement.NoFallAndJesusCheck;
import com.narostudios.perfectanticheat.core.checks.movement.SpeedCheck;
import com.narostudios.perfectanticheat.core.checks.network.ProtocolSequenceCheck;
import com.narostudios.perfectanticheat.core.checks.player.PlayerActionCheck;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;
import com.narostudios.perfectanticheat.core.state.PlayerStateEngine;
import com.narostudios.perfectanticheat.core.violation.ViolationEngine;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Central packet processing pipeline coordinating state, latency compensation, checks, and violations.
 */
public final class PacketEngine {
    private final AnticheatConfig config;
    private final PlayerStateEngine stateEngine;
    private final ViolationEngine violationEngine;
    private final ProtocolSequenceCheck protocolCheck = new ProtocolSequenceCheck();
    private final List<Check> checks;

    public PacketEngine(AnticheatConfig config) {
        this.config = Objects.requireNonNull(config, "config");
        this.stateEngine = new PlayerStateEngine(config.replayBufferCapacity());
        this.violationEngine = new ViolationEngine(config);
        this.checks = List.of(
                protocolCheck,
                new FlyCheck(),
                new SpeedCheck(config),
                new NoFallAndJesusCheck(),
                new CombatCheck(config),
                new PlayerActionCheck()
        );
    }

    public List<ViolationEvent> process(String playerName, PacketFrame frame) {
        PlayerStateEngine.PlayerState state = stateEngine.getOrCreate(frame.playerId());
        synchronized (state) {
            if (!frame.hasFiniteCoordinates()) {
                CheckResult protoRes = protocolCheck.evaluate(frame, state.lastAnyFrame(), state.latency().estimatedRttMs());
                List<ViolationEvent> alerts = new ArrayList<>(1);
                violationEngine.record(frame.playerId(), playerName, protocolCheck, protoRes, frame.timestampNanos())
                        .ifPresent(alerts::add);
                return List.copyOf(alerts);
            }

            if (frame.type() == PacketType.KEEP_ALIVE_ACK || frame.type() == PacketType.PING_ACK) {
                state.completePendingPing(frame.sequenceId(), frame.timestampNanos());
                state.recordNonMovementFrame(frame);
                return List.of();
            }

            if (frame.type() == PacketType.ATTACK_ENTITY) {
                state.recordAttack(frame.timestampNanos());
            }

            PacketFrame previousMovement = state.lastMovementFrame();
            double rtt = state.latency().estimatedRttMs();
            List<ViolationEvent> alerts = new ArrayList<>();

            for (Check check : checks) {
                PacketFrame prev = check == protocolCheck ? state.lastAnyFrame() : previousMovement;
                CheckResult res = check.evaluate(frame, prev, rtt);
                if (res.flagged()) {
                    violationEngine.record(frame.playerId(), playerName, check, res, frame.timestampNanos())
                            .ifPresent(alerts::add);
                }
            }

            if (isMovementPacket(frame.type())) {
                state.updateMovementFrame(frame);
            } else {
                state.recordNonMovementFrame(frame);
            }
            return List.copyOf(alerts);
        }
    }

    private static boolean isMovementPacket(PacketType type) {
        return type == PacketType.POSITION
                || type == PacketType.POSITION_LOOK
                || type == PacketType.LOOK
                || type == PacketType.FLYING;
    }

    public PlayerStateEngine stateEngine() {
        return stateEngine;
    }

    public ViolationEngine violationEngine() {
        return violationEngine;
    }

    public AnticheatConfig config() {
        return config;
    }
}
