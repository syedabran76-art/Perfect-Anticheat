package com.narostudios.perfectanticheat.paper;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.event.UserDisconnectEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType.Play.Client;
import com.github.retrooper.packetevents.protocol.packettype.PacketType.Play.Server;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.world.chunk.BaseChunk;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientKeepAlive;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPong;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientVehicleMove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerChunkData;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityVelocity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerKeepAlive;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerMultiBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPing;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPassengers;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUnloadChunk;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.PacketEngine;
import com.narostudios.perfectanticheat.core.state.PlayerStateEngine;
import com.narostudios.perfectanticheat.core.world.BlockCategory;
import com.narostudios.perfectanticheat.core.world.CompensatedChunk;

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
            var vec = velocity.getVelocity();
            PlayerStateEngine.PlayerState state = packetEngine.stateEngine().getOrCreate(playerId);
            state.entities().setEntityVelocity(velocity.getEntityId(), vec.getX(), vec.getY(), vec.getZ());
            if (velocity.getEntityId() != event.getUser().getEntityId()) {
                return;
            }
            environmentSampler.recordKnockback(playerId);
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
        } else if (event.getPacketType() == Server.CHUNK_DATA) {
            handleChunkData(event, playerId);
        } else if (event.getPacketType() == Server.UNLOAD_CHUNK) {
            WrapperPlayServerUnloadChunk unload = new WrapperPlayServerUnloadChunk(event);
            packetEngine.stateEngine().getOrCreate(playerId).world().unloadChunk(unload.getChunkX(), unload.getChunkZ());
        } else if (event.getPacketType() == Server.BLOCK_CHANGE) {
            WrapperPlayServerBlockChange bc = new WrapperPlayServerBlockChange(event);
            var pos = bc.getBlockPosition();
            String mat = bc.getBlockState() != null && bc.getBlockState().getType() != null
                    ? bc.getBlockState().getType().getName() : "air";
            packetEngine.stateEngine().getOrCreate(playerId).world()
                    .setBlock(pos.getX(), pos.getY(), pos.getZ(), BlockCategory.fromMaterialName(mat));
        } else if (event.getPacketType() == Server.MULTI_BLOCK_CHANGE) {
            WrapperPlayServerMultiBlockChange mbc = new WrapperPlayServerMultiBlockChange(event);
            var clientVer = event.getUser().getClientVersion();
            var world = packetEngine.stateEngine().getOrCreate(playerId).world();
            for (var block : mbc.getBlocks()) {
                WrappedBlockState bs = clientVer != null ? block.getBlockState(clientVer) : WrappedBlockState.getByGlobalId(block.getBlockId());
                String mat = bs != null && bs.getType() != null ? bs.getType().getName() : "air";
                world.setBlock(block.getX(), block.getY(), block.getZ(), BlockCategory.fromMaterialName(mat));
            }
        } else if (event.getPacketType() == Server.RESPAWN) {
            PlayerStateEngine.PlayerState state = packetEngine.stateEngine().getOrCreate(playerId);
            state.world().clearWorld("");
            state.entities().clear();
            state.setUsingItem(false);
        } else if (event.getPacketType() == Server.SPAWN_ENTITY) {
            WrapperPlayServerSpawnEntity spawn = new WrapperPlayServerSpawnEntity(event);
            var pos = spawn.getPosition();
            String entityType = spawn.getEntityType() != null ? spawn.getEntityType().getName().toString() : "UNKNOWN";
            int proto = event.getUser().getClientVersion() != null ? event.getUser().getClientVersion().getProtocolVersion() : 0;
            packetEngine.stateEngine().getOrCreate(playerId).entities()
                    .spawnEntity(spawn.getEntityId(), entityType, pos.getX(), pos.getY(), pos.getZ(), proto, now);
        } else if (event.getPacketType() == Server.ENTITY_RELATIVE_MOVE) {
            WrapperPlayServerEntityRelativeMove move = new WrapperPlayServerEntityRelativeMove(event);
            packetEngine.stateEngine().getOrCreate(playerId).entities()
                    .moveEntityRelative(move.getEntityId(), move.getDeltaX(), move.getDeltaY(), move.getDeltaZ(), now);
        } else if (event.getPacketType() == Server.ENTITY_TELEPORT) {
            WrapperPlayServerEntityTeleport tp = new WrapperPlayServerEntityTeleport(event);
            var pos = tp.getPosition();
            packetEngine.stateEngine().getOrCreate(playerId).entities()
                    .teleportEntity(tp.getEntityId(), pos.getX(), pos.getY(), pos.getZ(), now);
        } else if (event.getPacketType() == Server.DESTROY_ENTITIES) {
            WrapperPlayServerDestroyEntities destroy = new WrapperPlayServerDestroyEntities(event);
            packetEngine.stateEngine().getOrCreate(playerId).entities().destroyEntities(destroy.getEntityIds());
        } else if (event.getPacketType() == Server.SET_PASSENGERS) {
            WrapperPlayServerSetPassengers passengers = new WrapperPlayServerSetPassengers(event);
            packetEngine.stateEngine().getOrCreate(playerId).entities()
                    .setPassengers(passengers.getEntityId(), passengers.getPassengers());
        }
    }

    private void handleChunkData(PacketSendEvent event, UUID playerId) {
        try {
            WrapperPlayServerChunkData chunkPacket = new WrapperPlayServerChunkData(event);
            var column = chunkPacket.getColumn();
            if (column == null) {
                return;
            }
            CompensatedChunk chunk = packetEngine.stateEngine().getOrCreate(playerId)
                    .world().loadChunk(column.getX(), column.getZ());
            BaseChunk[] sections = column.getChunks();
            if (sections == null) {
                return;
            }
            var clientVer = event.getUser().getClientVersion();
            int baseSectionY = CompensatedChunk.MIN_Y;
            for (int s = 0; s < sections.length && s < CompensatedChunk.SECTION_COUNT; s++) {
                BaseChunk section = sections[s];
                if (section == null || section.isEmpty()) {
                    continue;
                }
                int sectionY = baseSectionY + (s << 4);
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            WrappedBlockState state = clientVer != null
                                    ? section.get(clientVer, x, y, z)
                                    : section.get(x, y, z);
                            if (state != null && state.getType() != null) {
                                BlockCategory cat = BlockCategory.fromMaterialName(state.getType().getName());
                                if (cat != BlockCategory.AIR) {
                                    chunk.setBlock(x, sectionY + y, z, cat);
                                }
                            }
                        }
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Malformed or partial chunk packet must never crash Netty or trigger false positives.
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
            double eyeY = py + environmentSampler.eyeHeight(playerId);
            double targetDistance = 0.0;
            if (prev != null) {
                double rewound = state.entities().rewindDistance(
                        interact.getEntityId(), px, eyeY, pz,
                        now, state.latency().estimatedRttMs(), state.latency().jitterMs()
                );
                targetDistance = rewound >= 0.0
                        ? rewound
                        : environmentSampler.computeEyeToEntityDistance(px, eyeY, pz, interact.getEntityId());
            }
            return new PacketFrame(playerId, PacketType.ATTACK_ENTITY, now, px, py, pz, pyaw, ppitch, pground, inLiquid, gliding, targetDistance, state.nextSequenceId());
        }
        if (type == Client.PLAYER_BLOCK_PLACEMENT) {
            return new PacketFrame(playerId, PacketType.BLOCK_PLACE, now, px, py, pz, pyaw, ppitch, pground, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.USE_ITEM) {
            state.setUsingItem(true);
            return new PacketFrame(playerId, PacketType.USE_ITEM, now, px, py, pz, pyaw, ppitch, pground, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging digging = new WrapperPlayClientPlayerDigging(event);
            if (digging.getAction() == DiggingAction.RELEASE_USE_ITEM || digging.getAction() == DiggingAction.DROP_ITEM || digging.getAction() == DiggingAction.DROP_ITEM_STACK) {
                state.setUsingItem(false);
            }
            PacketType mapped = digging.getAction() == DiggingAction.SWAP_ITEM_WITH_OFFHAND
                    ? PacketType.OFFHAND_SWAP
                    : PacketType.BLOCK_DIG;
            return new PacketFrame(playerId, mapped, now, px, py, pz, pyaw, ppitch, pground, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.HELD_ITEM_CHANGE) {
            state.setUsingItem(false);
            return new PacketFrame(playerId, PacketType.HELD_ITEM_SLOT, now, px, py, pz, pyaw, ppitch, pground, false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.VEHICLE_MOVE) {
            WrapperPlayClientVehicleMove vm = new WrapperPlayClientVehicleMove(event);
            var pos = vm.getPosition();
            return new PacketFrame(playerId, PacketType.VEHICLE_MOVE, now, pos.getX(), pos.getY(), pos.getZ(), vm.getYaw(), vm.getPitch(), vm.isOnGround(), inLiquid, false, 0.0, state.nextSequenceId());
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
