package com.narostudios.perfectanticheat.paper;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType.Play.Client;
import com.github.retrooper.packetevents.protocol.packettype.PacketType.Play.Server;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientKeepAlive;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPong;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerKeepAlive;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPing;
import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PacketType;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.PacketEngine;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;
import com.narostudios.perfectanticheat.core.state.PlayerStateEngine;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;

/**
 * Paper & Folia entrypoint integrating PacketEvents wrappers with Perfect Anticheat's core engine.
 */
public final class PerfectAnticheatPlugin extends JavaPlugin implements Listener {
    private PacketEngine packetEngine;
    private PacketListenerCommon packetListener;

    @Override
    public void onEnable() {
        this.packetEngine = new PacketEngine(AnticheatConfig.defaults());
        getServer().getPluginManager().registerEvents(this, this);

        this.packetListener = PacketEvents.getAPI().getEventManager().registerListener(new PacketListenerAbstract(PacketListenerPriority.NORMAL) {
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
                }
            }

            @Override
            public void onPacketReceive(PacketReceiveEvent event) {
                if (event.getUser() == null || event.getUser().getUUID() == null) {
                    return;
                }
                UUID playerId = event.getUser().getUUID();
                String name = event.getUser().getName() != null ? event.getUser().getName() : playerId.toString();
                PlayerStateEngine.PlayerState state = packetEngine.stateEngine().getOrCreate(playerId);
                PacketFrame frame = decodeFrame(event, playerId, state);
                if (frame == null) {
                    return;
                }

                List<ViolationEvent> alerts = packetEngine.process(name, frame);
                if (!alerts.isEmpty()) {
                    getServer().getAsyncScheduler().runNow(PerfectAnticheatPlugin.this, task -> {
                        for (ViolationEvent alert : alerts) {
                            getLogger().info("[PerfectAC] " + alert.playerName() + " flagged " + alert.checkName()
                                    + " VL=" + String.format("%.2f", alert.totalViolationLevel())
                                    + " (" + alert.evidence() + ")");
                        }
                    });
                }
            }
        });
        getLogger().info("Perfect Anticheat enabled (Java 21 / Folia-ready).");
    }

    @Override
    public void onDisable() {
        if (packetListener != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
            packetListener = null;
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        packetEngine.stateEngine().remove(playerId);
        packetEngine.violationEngine().remove(playerId);
    }

    private PacketFrame decodeFrame(PacketReceiveEvent event, UUID playerId, PlayerStateEngine.PlayerState state) {
        long now = System.nanoTime();
        var type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
            PacketFrame prev = state.lastMovementFrame();
            double x = flying.hasPositionChanged() ? flying.getLocation().getX() : (prev != null ? prev.x() : 0.0);
            double y = flying.hasPositionChanged() ? flying.getLocation().getY() : (prev != null ? prev.y() : 0.0);
            double z = flying.hasPositionChanged() ? flying.getLocation().getZ() : (prev != null ? prev.z() : 0.0);
            float yaw = flying.hasRotationChanged() ? flying.getLocation().getYaw() : (prev != null ? prev.yaw() : 0.0f);
            float pitch = flying.hasRotationChanged() ? flying.getLocation().getPitch() : (prev != null ? prev.pitch() : 0.0f);
            PacketType mapped = (flying.hasPositionChanged() && flying.hasRotationChanged()) ? PacketType.POSITION_LOOK
                    : (flying.hasPositionChanged() ? PacketType.POSITION
                    : (flying.hasRotationChanged() ? PacketType.LOOK : PacketType.FLYING));
            return new PacketFrame(playerId, mapped, now, x, y, z, yaw, pitch, flying.isOnGround(), false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
                return null;
            }
            PacketFrame prev = state.lastMovementFrame();
            return new PacketFrame(playerId, PacketType.ATTACK_ENTITY, now,
                    prev != null ? prev.x() : 0.0, prev != null ? prev.y() : 0.0, prev != null ? prev.z() : 0.0,
                    prev != null ? prev.yaw() : 0.0f, prev != null ? prev.pitch() : 0.0f,
                    prev != null && prev.onGround(), false, false, 0.0, state.nextSequenceId());
        }
        if (type == Client.KEEP_ALIVE) {
            long id = new WrapperPlayClientKeepAlive(event).getId();
            return new PacketFrame(playerId, PacketType.KEEP_ALIVE_ACK, now, 0.0, 0.0, 0.0, 0.0f, 0.0f, true, false, false, 0.0, id);
        }
        if (type == Client.PONG) {
            int id = new WrapperPlayClientPong(event).getId();
            return new PacketFrame(playerId, PacketType.PING_ACK, now, 0.0, 0.0, 0.0, 0.0f, 0.0f, true, false, false, 0.0, id);
        }
        return null;
    }

    public PacketEngine packetEngine() {
        return packetEngine;
    }
}
