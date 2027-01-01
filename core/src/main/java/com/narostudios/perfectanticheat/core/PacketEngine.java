package com.narostudios.perfectanticheat.core;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckResult;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.api.PlayerProfileSnapshot;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.checks.combat.AimAnalysisCheck;
import com.narostudios.perfectanticheat.core.checks.combat.AutoClickerCheck;
import com.narostudios.perfectanticheat.core.checks.combat.CombatCheck;
import com.narostudios.perfectanticheat.core.checks.combat.CriticalsCheck;
import com.narostudios.perfectanticheat.core.checks.combat.MaceAndSwapCheck;
import com.narostudios.perfectanticheat.core.checks.combat.VelocityCheck;
import com.narostudios.perfectanticheat.core.checks.movement.FlyCheck;
import com.narostudios.perfectanticheat.core.checks.movement.NoFallAndJesusCheck;
import com.narostudios.perfectanticheat.core.checks.movement.NoSlowCheck;
import com.narostudios.perfectanticheat.core.checks.movement.PhaseAndStepCheck;
import com.narostudios.perfectanticheat.core.checks.movement.SpeedCheck;
import com.narostudios.perfectanticheat.core.checks.movement.VehicleCheck;
import com.narostudios.perfectanticheat.core.checks.network.FakeLagAndBlinkCheck;
import com.narostudios.perfectanticheat.core.checks.network.ProtocolSequenceCheck;
import com.narostudios.perfectanticheat.core.checks.network.TimingAnomalyCheck;
import com.narostudios.perfectanticheat.core.checks.player.PlayerActionCheck;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;
import com.narostudios.perfectanticheat.core.state.PlayerStateEngine;
import com.narostudios.perfectanticheat.core.violation.EvidenceCorrelator;
import com.narostudios.perfectanticheat.core.violation.ViolationEngine;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Central packet processing pipeline coordinating state, latency compensation, evidence correlation, checks, and violations.
 */
public final class PacketEngine {
    private volatile AnticheatConfig config;
    private final PlayerStateEngine stateEngine;
    private final ViolationEngine violationEngine;
    private final EvidenceCorrelator correlator = new EvidenceCorrelator();
    private final ProtocolSequenceCheck protocolCheck = new ProtocolSequenceCheck();
    private volatile List<Check> checks;

    public PacketEngine(AnticheatConfig config) {
        this.config = Objects.requireNonNull(config, "config");
        this.stateEngine = new PlayerStateEngine(config.replayBufferCapacity());
        this.violationEngine = new ViolationEngine(config);
        this.checks = buildChecks(config);
    }

    private List<Check> buildChecks(AnticheatConfig cfg) {
        return List.of(
                protocolCheck,
                new TimingAnomalyCheck(),
                new FakeLagAndBlinkCheck(),
                new FlyCheck(),
                new SpeedCheck(cfg),
                new NoFallAndJesusCheck(),
                new NoSlowCheck(),
                new PhaseAndStepCheck(stateEngine),
                new VehicleCheck(),
                new CombatCheck(cfg),
                new AimAnalysisCheck(cfg),
                new MaceAndSwapCheck(),
                new AutoClickerCheck(cfg),
                new VelocityCheck(),
                new CriticalsCheck(),
                new PlayerActionCheck()
        );
    }

    public List<ViolationEvent> process(String playerName, PacketFrame frame) {
        return process(playerName, frame, EnvironmentContext.NORMAL);
    }

    public List<ViolationEvent> process(String playerName, PacketFrame frame, EnvironmentContext env) {
        AnticheatConfig activeConfig = this.config;
        EnvironmentContext safeEnv = env == null ? EnvironmentContext.NORMAL : env;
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
                return List.of();
            }

            if (frame.type() == PacketType.SERVER_VELOCITY) {
                double rtt = state.latency().estimatedRttMs();
                for (Check check : checks) {
                    if (check instanceof VelocityCheck && activeConfig.isCheckEnabled(check.name())) {
                        check.evaluate(frame, state.lastMovementFrame(), rtt, safeEnv);
                    }
                }
                return List.of();
            }

            if (frame.type() == PacketType.ATTACK_ENTITY) {
                state.recordAttack(frame.timestampNanos());
            }

            PacketFrame previousMovement = state.lastMovementFrame();
            double rtt = state.latency().estimatedRttMs();
            double jitter = state.latency().jitterMs();
            List<ViolationEvent> alerts = new ArrayList<>();

            for (Check check : checks) {
                if (!activeConfig.isCheckEnabled(check.name())) {
                    continue;
                }
                PacketFrame prev = (check == protocolCheck || check instanceof TimingAnomalyCheck || check instanceof AutoClickerCheck)
                        ? state.lastAnyFrame()
                        : previousMovement;
                CheckResult raw = check.evaluate(frame, prev, rtt, safeEnv);
                if (safeEnv.joinOrTeleportGrace() && check != protocolCheck) {
                    continue;
                }
                CheckResult correlated = correlator.correlate(
                        frame.playerId(),
                        check.name(),
                        check.category(),
                        raw,
                        rtt,
                        jitter,
                        safeEnv,
                        activeConfig.minCorrelatedConfidence(),
                        frame.timestampNanos()
                );
                if (correlated.flagged()) {
                    violationEngine.record(frame.playerId(), playerName, check, correlated, frame.timestampNanos())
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

    public PlayerProfileSnapshot profileSnapshot(UUID playerId, String playerName) {
        PlayerStateEngine.PlayerState state = stateEngine.getOrCreate(playerId);
        synchronized (state) {
            return new PlayerProfileSnapshot(
                    playerId,
                    playerName,
                    state.latency().estimatedRttMs(),
                    state.latency().jitterMs(),
                    state.airTicks(),
                    state.recentClicks(),
                    violationEngine.snapshotFor(playerId),
                    state.replay().snapshot()
            );
        }
    }

    public synchronized void updateConfig(AnticheatConfig newConfig) {
        this.config = Objects.requireNonNull(newConfig, "newConfig");
        this.violationEngine.updateConfig(newConfig);
        this.checks = buildChecks(newConfig);
    }

    public List<Check> registeredChecks() {
        return checks;
    }

    private static boolean isMovementPacket(PacketType type) {
        return type == PacketType.POSITION
                || type == PacketType.POSITION_LOOK
                || type == PacketType.LOOK
                || type == PacketType.FLYING;
    }

    public void removePlayer(UUID playerId) {
        if (playerId == null) {
            return;
        }
        stateEngine.remove(playerId);
        violationEngine.remove(playerId);
        correlator.removePlayer(playerId);
        for (Check check : checks) {
            check.removePlayer(playerId);
        }
    }

    public PlayerStateEngine stateEngine() {
        return stateEngine;
    }

    public ViolationEngine violationEngine() {
        return violationEngine;
    }

    public EvidenceCorrelator correlator() {
        return correlator;
    }

    public AnticheatConfig config() {
        return config;
    }
}
