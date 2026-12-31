package com.narostudios.perfectanticheat.paper;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.event.UserDisconnectEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType.Play.Client;
import com.github.retrooper.packetevents.protocol.packettype.PacketType.Play.Server;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientKeepAlive;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPong;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityVelocity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerKeepAlive;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPing;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.PacketEngine;
import com.narostudios.perfectanticheat.core.state.PlayerStateEngine;

import java.util.List;
import java.util.UUID;

/**
 * PacketEvents Netty listener bridging incoming/outgoing packets to PacketEngine,
 * VelocityCheck (ENTITY_VELOCITY -> SERVER_VELOCITY), and safe ground position tracking.
 */
public final class PacketEventsBridge extends PacketListenerAbstract {
    private final PacketEngine packetEngine;
    private final PaperEnvironmentSampler environmentSampler;
    private final AlertManager alertManager;
    private final PunishmentManager punishmentManager;

    public PacketEventsBridge(
            PacketEngine packetEngine,
            PaperEnvironmentSampler environmentSampler,
            AlertManager alertManager,
            PunishmentManager punishmentManager
    ) {
        super(PacketListenerPriority.NORMAL);
        this.packetEngine = packetEngine;
        this.environmentSampler = environmentSampler;
        this.alertManager = alertManager;
        this.punishmentManager = punishmentManager;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getUser() == null || event.getUser().getUUID() == null) {
            return;
        }
        UUID playerId = event.getUser().getUUID();
        long now = System.nanoTime();
        if (event.getPacketType() == Server.KEEP_ALIVE) {
            long id = new WrapperPlayServerKeepAlive(event).getId();
            packetEngine.stateEngine().getOrCreate(playerId).registerPendingPing(id, now);
        } else if (event.getPacketType() == Server.PING) {
            int id = new WrapperPlayServerPing(event).getId();
            packetEngine.stateEngine().getOrCreate(playerId).registerPendingPing(id, now);
        } else if (event.getPacketType() == Server.ENTITY_VELOCITY) {
            WrapperPlayServerEntityVelocity velocity = new WrapperPlayServerEntityVelocity(event);
            if (velocity.getEntityId() != event.getUser().getEntityId()) {
                return;
            }
            var vec = velocity.getVelocity();
            environmentSampler.recordKnockback(playerId);
            PlayerStateEngine.PlayerState state = packetEngine.stateEngine().getOrCreate(playerId);
            String name = event.getUser().getName() != null ? event.getUser().getName() : playerId.toString();
            PacketFrame velFrame = new PacketFrame(
                    playerId,
                    PacketType.SERVER_VELOCITY,
                    now,
                    vec.getX(),
                    vec.getY(),
                    vec.getZ(),
                    0.0f,
                    0.0f,
                    false,
                    false,
                    false,
                    0.0,
                    state.nextSequenceId()
            );
            EnvironmentContext env = environmentSampler.environmentFor(playerId);
            packetEngine.process(name, velFrame, env);
        } else if (event.getPacketType() == Server.PLAYER_POSITION_AND_LOOK) {
            environmentSampler.markJoinOrTeleportGrace(playerId, PaperEnvironmentSampler.JOIN_OR_TELEPORT_GRACE_NANOS);
            punishmentManager.clearSafePosition(playerId);
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getUser() == null || event.getUser().getUUID() == null) {
            return;
        }
        UUID playerId = event.getUser().getUUID();
        String name = event.getUser().getName() != null ? event.getUser().getName() : playerId.toString();
        var clientVersion = event.getUser().getClientVersion();
        if (clientVersion != null && clientVersion.getProtocolVersion() > 0) {
            environmentSampler.recordClientProtocolVersion(playerId, clientVersion.getProtocolVersion());
        }

        PlayerStateEngine.PlayerState state = packetEngine.stateEngine().getOrCreate(playerId);
        PacketFrame frame = decodeFrame(event, playerId, state);
        if (frame == null) {
            return;
        }

        EnvironmentContext env = environmentSampler.environmentFor(playerId);
        List<ViolationEvent> alerts = packetEngine.process(name, frame, env);

        if (alerts.isEmpty()
                && (frame.type() == PacketType.POSITION || frame.type() == PacketType.POSITION_LOOK)
                && frame.onGround()
                && !frame.inLiquid()
                && frame.hasFiniteCoordinates()) {
            punishmentManager.recordSafePosition(playerId, frame.x(), frame.y(), frame.z(), frame.yaw(), frame.pitch());
        }

        if (!alerts.isEmpty()) {
            double rttMs = state.latency().estimatedRttMs();
            alertManager.dispatchAlerts(alerts, rttMs, env.serverTps());
            punishmentManager.handleViolations(playerId, name, alerts, env, rttMs);
        }
    }

    @Override
    public void onUserDisconnect(UserDisconnectEvent event) {
        if (event.getUser() == null || event.getUser().getUUID() == null) {
            return;
        }
        UUID playerId = event.getUser().getUUID();
        environmentSampler.removePlayer(playerId);
        packetEngine.removePlayer(playerId);
        punishmentManager.removeVolatilePlayer(playerId);
        alertManager.removePlayer(playerId);
    }

    private PacketFrame decodeFrame(PacketReceiveEvent event, UUID playerId, PlayerStateEngine.PlayerState state) {
        long now = System.nanoTime();
        var type = event.getPacketType();
        PacketFrame prev = state.lastMovementFrame();
        double px = prev != null ? prev.x() : 0.0;
        double py = prev != null ? prev.y() : 0.0;
        double pz = prev != null ? prev.z() : 0.0;
        float pyaw = prev != null ? prev.yaw() : 0.0f;
        float ppitch = prev != null ? prev.pitch() : 0.0f;
        boolean pground = prev != null && prev.onGround();

        boolean inLiquid = environmentSampler.isInLiquid(playerId);
        boolean gliding = environmentSampler.isGliding(playerId);

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
            if (!flying.hasPositionChanged() && prev == null) {
                return null;
            }
            double x = flying.hasPositionChanged() ? flying.getLocation().getX() : px;
            double y = flying.hasPositionChanged() ? flying.getLocation().getY() : py;
            double z = flying.hasPositionChanged() ? flying.getLocation().getZ() : pz;
            float yaw = flying.hasRotationChanged() ? flying.getLocation().getYaw() : pyaw;
            float pitch = flying.hasRotationChanged() ? flying.getLocation().getPitch() : ppitch;
            PacketType mapped = (flying.hasPositionChanged() && flying.hasRotationChanged()) ? PacketType.POSITION_LOOK
                    : (flying.hasPositionChanged() ? PacketType.POSITION
                    : (flying.hasRotationChanged() ? PacketType.LOOK : PacketType.FLYING));
            return new PacketFrame(playerId, mapped, now, x, y, z, yaw, pitch, flying.isOnGround(), inLiquid, gliding, 0.0, state.nextSequenceId());
        }
        if (type == Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
                return null;
            }
            double targetDistance = prev != null
                    ? environmentSampler.computeEyeToEntityDistance(px, py + environmentSampler.eyeHeight(playerId), pz, interact.getEntityId())
                    : 0.0;
            return new PacketFrame(playerId, PacketType.ATTACK_ENTITY, now, px, py, pz, pyaw, ppitch, pground, inLiquid, gliding, targetDistance, state.nextSequenceId());
        }
        if (type == Client.PLAYER_BLOCK_PLACEMENT) {
            return new PacketFrame(playerId, PacketType.BLOCK_PLACE, now, px, py, pz, pyaw, ppitch, pground, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.USE_ITEM) {
            return new PacketFrame(playerId, PacketType.USE_ITEM, now, px, py, pz, pyaw, ppitch, pground, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging digging = new WrapperPlayClientPlayerDigging(event);
            PacketType mapped = digging.getAction() == DiggingAction.SWAP_ITEM_WITH_OFFHAND
                    ? PacketType.OFFHAND_SWAP
                    : PacketType.BLOCK_DIG;
            return new PacketFrame(playerId, mapped, now, px, py, pz, pyaw, ppitch, pground, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.HELD_ITEM_CHANGE) {
            return new PacketFrame(playerId, PacketType.HELD_ITEM_SLOT, now, px, py, pz, pyaw, ppitch, pground, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.CLICK_WINDOW) {
            return new PacketFrame(playerId, PacketType.INVENTORY_CLICK, now, px, py, pz, pyaw, ppitch, pground, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.KEEP_ALIVE) {
            long id = new WrapperPlayClientKeepAlive(event).getId();
            state.completePendingPing(id, now);
            return new PacketFrame(playerId, PacketType.KEEP_ALIVE_ACK, now, 0.0, 0.0, 0.0, 0.0f, 0.0f, true, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.PONG) {
            int id = new WrapperPlayClientPong(event).getId();
            state.completePendingPing(id, now);
            return new PacketFrame(playerId, PacketType.PING_ACK, now, 0.0, 0.0, 0.0, 0.0f, 0.0f, true, false, false, 0.0, state.nextSequenceId());
        }
        return null;
    }
}
